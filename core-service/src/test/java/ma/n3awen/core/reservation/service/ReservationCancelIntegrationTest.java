package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.repository.ReservationCancelRepository;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.support.MutableClock;
import ma.n3awen.core.user.service.UserService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Annulation d'une réservation sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : définition de
 * terminé de N3W-23. La réservation passe par le vrai ReservationService, avec une horloge simulée.
 * Chaque test crée ses propres données : l'ordre d'exécution n'a pas d'importance.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReservationCancelIntegrationTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;

    private static final MutableClock clock = new MutableClock(Instant.now());
    private static OutboxService outbox;
    private static ReservationService reservationService;
    private static ReservationCancelService cancelService;
    private static ReservationReleaseRepository releaseRepository;

    @BeforeAll
    static void start() {
        postgres = new GenericContainer<>("postgis/postgis:16-3.4")
                .withEnv("POSTGRES_DB", "n3awen")
                .withEnv("POSTGRES_USER", "test")
                .withEnv("POSTGRES_PASSWORD", "test")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));
        postgres.start();

        String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/n3awen";
        Flyway.configure().dataSource(url, "test", "test")
                .schemas("core").defaultSchema("core").createSchemas(true)
                .locations("classpath:db/migration").load().migrate();

        dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");
        jdbc = JdbcClient.create(dataSource);

        var donationState = new DonationStateService(new DonationStateRepository(jdbc));
        var properties = new N3awenProperties(null, null, new N3awenProperties.Reservation(Duration.ofMinutes(15), 3),
                null, null, null, null);
        outbox = mock(OutboxService.class);
        reservationService = new ReservationService(mock(UserService.class), donationState,
                new ReservationRepository(jdbc), outbox, new BCryptPasswordEncoder(4), properties, clock);
        cancelService = new ReservationCancelService(new ReservationCancelRepository(jdbc), donationState, outbox,
                clock);
        releaseRepository = new ReservationReleaseRepository(jdbc);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private record Scenario(UUID donor, UUID association, UUID donation, UUID reservation) {
    }

    private static Scenario reserve() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(donor);
        var reserved = reservationService.reserve(association, donation, UUID.randomUUID()).reservation();
        return new Scenario(donor, association, donation, reserved.id());
    }

    private static UUID insertUser(String type) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, "Compte " + type);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    /** Heure limite dans 2 h ; created_at 5 h avant pour respecter chk_donation_expire. */
    private static UUID insertDonation(UUID donor) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, 'Don', 'PLAT', 10, 5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + interval '2 hours', 'AVAILABLE', now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.executeUpdate();
        }
        return id;
    }

    private static String reservationStatus(UUID id) {
        return jdbc.sql("SELECT status FROM reservations WHERE id = ?").param(id)
                .query((rs, i) -> rs.getString(1)).single();
    }

    private static String donationStatus(UUID id) {
        return jdbc.sql("SELECT status FROM donations WHERE id = ?").param(id)
                .query((rs, i) -> rs.getString(1)).single();
    }

    private static void assertRefused(UUID user, UUID reservation, ErrorCode expected) {
        assertThatThrownBy(() -> cancelService.cancel(user, reservation))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(expected));
    }

    private static void verifyCancelledEvents(UUID donation, int times) {
        verify(outbox, times(times)).publish(eq(Topics.DONATION_CANCELLED), eq(donation), any());
    }

    @Test
    void the_association_cancels_its_reservation_and_the_donation_is_available_again() throws Exception {
        var s = reserve();
        assertThat(donationStatus(s.donation())).isEqualTo("RESERVED");

        cancelService.cancel(s.association(), s.reservation());

        assertThat(reservationStatus(s.reservation())).isEqualTo("CANCELLED");
        assertThat(donationStatus(s.donation())).isEqualTo("AVAILABLE");
        verify(outbox).publish(Topics.DONATION_CANCELLED, s.donation(),
                new DonationCancelled(s.donation(), s.donor(), s.association(), "ASSOCIATION", s.reservation()));
    }

    @Test
    void the_donor_can_cancel_the_reservation_of_their_donation() throws Exception {
        var s = reserve();

        cancelService.cancel(s.donor(), s.reservation());

        assertThat(reservationStatus(s.reservation())).isEqualTo("CANCELLED");
        assertThat(donationStatus(s.donation())).isEqualTo("AVAILABLE");
        verify(outbox).publish(Topics.DONATION_CANCELLED, s.donation(),
                new DonationCancelled(s.donation(), s.donor(), s.association(), "DONOR", s.reservation()));
    }

    @Test
    void another_association_or_another_donor_cannot_cancel_it() throws Exception {
        var s = reserve();

        assertRefused(insertUser("ASSOCIATION"), s.reservation(), ErrorCode.RESERVATION_NOT_FOUND);
        assertRefused(insertUser("DONOR"), s.reservation(), ErrorCode.RESERVATION_NOT_FOUND);

        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");
        assertThat(donationStatus(s.donation())).isEqualTo("RESERVED");
        verifyCancelledEvents(s.donation(), 0);
    }

    @Test
    void a_second_cancellation_is_refused_and_publishes_nothing_more() throws Exception {
        var s = reserve();
        cancelService.cancel(s.association(), s.reservation());

        assertRefused(s.association(), s.reservation(), ErrorCode.RESERVATION_NOT_ACTIVE);
        assertRefused(s.donor(), s.reservation(), ErrorCode.RESERVATION_NOT_ACTIVE);

        verifyCancelledEvents(s.donation(), 1);
    }

    @Test
    void a_collected_reservation_cannot_be_cancelled() throws Exception {
        var s = reserve();
        jdbc.sql("UPDATE reservations SET status = 'COLLECTED' WHERE id = ?").param(s.reservation()).update();
        jdbc.sql("UPDATE donations SET status = 'COLLECTED' WHERE id = ?").param(s.donation()).update();

        assertRefused(s.association(), s.reservation(), ErrorCode.RESERVATION_NOT_ACTIVE);

        assertThat(donationStatus(s.donation())).isEqualTo("COLLECTED");
        verifyCancelledEvents(s.donation(), 0);
    }

    @Test
    void after_a_cancellation_the_donation_can_be_reserved_again_by_anyone() throws Exception {
        var s = reserve();
        cancelService.cancel(s.association(), s.reservation());
        UUID other = insertUser("ASSOCIATION");

        var again = reservationService.reserve(other, s.donation(), UUID.randomUUID());

        assertThat(again.created()).isTrue();
        assertThat(donationStatus(s.donation())).isEqualTo("RESERVED");
        // La réservation annulée ne compte pas dans le plafond de réservations actives de l'association.
        assertThat(reservationService.reserve(s.association(), insertDonation(s.donor()), UUID.randomUUID()).created())
                .isTrue();
    }

    @Test
    void a_cancellation_is_never_a_no_show() throws Exception {
        var s = reserve();
        cancelService.cancel(s.association(), s.reservation());
        clock.advance(Duration.ofHours(1));

        assertThat(releaseRepository.releaseExpired(clock.instant(), 100)).isEmpty();
        assertThat(releaseRepository.countNoShows(s.association(), clock.instant().minus(Duration.ofDays(30))))
                .isZero();
        assertThat(reservationStatus(s.reservation())).isEqualTo("CANCELLED");
    }

    @Test
    void after_the_deadline_it_cannot_be_cancelled_and_the_release_counts_it_as_a_no_show() throws Exception {
        var s = reserve();
        clock.advance(Duration.ofMinutes(16)); // le délai de 15 min est écoulé, le job n'est pas encore passé

        assertRefused(s.association(), s.reservation(), ErrorCode.RESERVATION_EXPIRED);
        assertRefused(s.donor(), s.reservation(), ErrorCode.RESERVATION_EXPIRED);
        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");

        var released = releaseRepository.releaseExpired(clock.instant(), 100);

        assertThat(released).extracting(ReservationReleaseRepository.Released::reservationId)
                .contains(s.reservation());
        assertThat(reservationStatus(s.reservation())).isEqualTo("RELEASED");
        assertThat(releaseRepository.countNoShows(s.association(), clock.instant().minus(Duration.ofDays(30))))
                .isEqualTo(1);
        verifyCancelledEvents(s.donation(), 0);
    }
}
