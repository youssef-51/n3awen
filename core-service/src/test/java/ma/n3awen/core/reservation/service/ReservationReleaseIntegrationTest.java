package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationReleased;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.support.MutableClock;
import ma.n3awen.core.user.service.UserService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Libération sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon).
 * Le test 2 rejoue le scénario 5 du mode demo avec une horloge simulée : TTL 1 min, sans attendre.
 */
@Testcontainers(disabledWithoutDocker = true)
/** Le scénario (test 2) libère tout ce qui est échu : il passe après le test sur le repository. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ReservationReleaseIntegrationTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;

    private static final MutableClock clock = new MutableClock(Instant.now());
    private static final OutboxService outbox = mock(OutboxService.class);
    private static ReservationRepository reservationRepository;
    private static ReservationReleaseRepository releaseRepository;
    private static ReservationService reservationService;
    private static ReservationReleaseService releaseService;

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
        // TTL de 1 minute : celui du profil demo
        var properties = new N3awenProperties(null, null, new N3awenProperties.Reservation(Duration.ofMinutes(1), 3),
                null, null, null, new N3awenProperties.Penalty(3, Duration.ofDays(30), 20, Duration.ofHours(24)));
        reservationRepository = new ReservationRepository(jdbc);
        releaseRepository = new ReservationReleaseRepository(jdbc);
        reservationService = new ReservationService(mock(UserService.class), donationState, reservationRepository,
                outbox, new BCryptPasswordEncoder(4), properties, clock);
        releaseService = new ReservationReleaseService(releaseRepository, donationState, outbox, properties, clock);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertUser(String type) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', 'Compte', ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    /** Don dont l'heure limite est dans 2 h ; created_at 5 h avant pour respecter chk_donation_expire. */
    private static UUID insertDonation(UUID donor, String status) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, 'Don', 'PLAT', 10, 5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + interval '2 hours', ?, now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setString(3, status);
            ps.executeUpdate();
        }
        return id;
    }

    private static UUID insertReservation(UUID donation, UUID association, String status, Instant expiresAt)
            throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status,
                                               pickup_code_hash, reserved_at, expires_at)
                     VALUES (?, ?, ?, ?, ?, 'x', now(), ?)
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donation);
            ps.setObject(3, association);
            ps.setObject(4, UUID.randomUUID());
            ps.setString(5, status);
            ps.setObject(6, java.time.OffsetDateTime.ofInstant(expiresAt, java.time.ZoneOffset.UTC));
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

    @Test
    @Order(1)
    void releases_only_active_reservations_past_their_deadline() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        Instant now = Instant.now();
        UUID overdue = insertReservation(insertDonation(donor, "RESERVED"), association, "ACTIVE", now.minusSeconds(60));
        UUID stillValid = insertReservation(insertDonation(donor, "RESERVED"), association, "ACTIVE", now.plusSeconds(600));
        UUID collected = insertReservation(insertDonation(donor, "RESERVED"), association, "COLLECTED", now.minusSeconds(60));

        var released = releaseRepository.releaseExpired(now, 100);

        assertThat(released).extracting(ReservationReleaseRepository.Released::reservationId)
                .containsExactly(overdue);
        assertThat(released.get(0).associationId()).isEqualTo(association);
        assertThat(reservationStatus(overdue)).isEqualTo("RELEASED");
        assertThat(reservationStatus(stillValid)).isEqualTo("ACTIVE");
        assertThat(reservationStatus(collected)).isEqualTo("COLLECTED");
        assertThat(releaseRepository.releaseExpired(now, 100)).isEmpty(); // pas de seconde libération
        assertThat(releaseRepository.countNoShows(association, now.minus(Duration.ofDays(30)))).isEqualTo(1);
    }

    @Test
    @Order(2)
    void scenario_5_a_reservation_not_collected_within_the_demo_ttl_frees_the_donation() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        UUID other = insertUser("ASSOCIATION");
        UUID donation = insertDonation(donor, "AVAILABLE");

        var reserved = reservationService.reserve(association, donation, UUID.randomUUID()).reservation();
        assertThat(donationStatus(donation)).isEqualTo("RESERVED");
        // Pendant le TTL, personne d'autre ne peut réserver et rien n'est libéré
        assertThatThrownBy(() -> reservationService.reserve(other, donation, UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_AVAILABLE));
        clock.advance(Duration.ofSeconds(59));
        releaseService.releaseExpiredReservations();
        assertThat(reservationStatus(reserved.id())).isEqualTo("ACTIVE");

        clock.advance(Duration.ofSeconds(2)); // 61 s après la réservation : le TTL de 1 min est écoulé
        releaseService.releaseExpiredReservations();

        assertThat(reservationStatus(reserved.id())).isEqualTo("RELEASED");
        assertThat(donationStatus(donation)).isEqualTo("AVAILABLE");
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_RELEASED), eq(donation), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationReleased(donation, reserved.id(), donor, association, 1));
        // Le don réapparaît : une autre association peut maintenant le réserver
        assertThat(reservationService.reserve(other, donation, UUID.randomUUID()).created()).isTrue();
        assertThat(donationStatus(donation)).isEqualTo("RESERVED");
        verify(outbox, org.mockito.Mockito.atLeastOnce()).publish(eq(Topics.DONATION_RESERVED), eq(donation), any());
    }
}
