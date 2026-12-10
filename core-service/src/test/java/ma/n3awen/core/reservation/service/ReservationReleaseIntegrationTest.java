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
import ma.n3awen.core.gamification.repository.PointsRepository;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.AdminEvents.AdminAlert;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.core.shared.event.DonationEvents.DonationReleased;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.support.MutableClock;
import ma.n3awen.core.user.repository.UserBlockRepository;
import ma.n3awen.core.user.service.UserBlockService;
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
    private static NoShowService noShowService;
    private static UserBlockService userBlocks;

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
                null, null, null, new N3awenProperties.Penalty(3, Duration.ofDays(30), 20, Duration.ofHours(24), 3, Duration.ofDays(90)));
        reservationRepository = new ReservationRepository(jdbc);
        releaseRepository = new ReservationReleaseRepository(jdbc);
        reservationService = new ReservationService(mock(UserService.class), donationState, reservationRepository,
                outbox, new BCryptPasswordEncoder(4), properties, clock);
        userBlocks = new UserBlockService(new UserBlockRepository(jdbc));
        noShowService = new NoShowService(releaseRepository, new PointsService(new PointsRepository(jdbc), outbox), userBlocks,
                outbox, properties);
        releaseService = new ReservationReleaseService(releaseRepository, donationState, outbox, noShowService, clock);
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


    /** blocked_until, ou null quand aucun blocage n'est posé (single() refuse un résultat nul, d'où list()). */
    private static Instant blockedUntilOf(UUID user) {
        var value = jdbc.sql("SELECT blocked_until FROM users WHERE id = ?").param(user)
                .query((rs, i) -> rs.getObject(1, java.time.OffsetDateTime.class)).list().get(0);
        return value == null ? null : value.toInstant();
    }

    private static int pointsOf(UUID user) {
        return jdbc.sql("SELECT points FROM users WHERE id = ?").param(user).query((rs, i) -> rs.getInt(1)).single();
    }

    private static int penaltyLines(UUID user) {
        return jdbc.sql("SELECT count(*) FROM point_history WHERE user_id = ? AND reason = 'PENALTY' AND points = -20")
                .param(user).query((rs, i) -> rs.getInt(1)).single();
    }

    /** Une réservation ACTIVE déjà échue depuis {@code secondsAgo} secondes à l'horloge simulée. */
    private static void overdueReservation(UUID donor, UUID association, long secondsAgo) throws Exception {
        insertReservation(insertDonation(donor, "RESERVED"), association, "ACTIVE",
                clock.instant().minusSeconds(secondsAgo));
    }

    private static void insertPenaltyLine(UUID user, Instant at) {
        jdbc.sql("INSERT INTO point_history (id, user_id, points, reason, created_at) VALUES (?, ?, -20, 'PENALTY', ?)")
                .param(UUID.randomUUID()).param(user).param(java.time.OffsetDateTime.ofInstant(at, java.time.ZoneOffset.UTC))
                .update();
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

    @Test
    @Order(3)
    void the_third_no_show_penalizes_blocks_and_restarts_the_counter_and_an_admin_can_lift_the_block() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        overdueReservation(donor, association, 30);
        overdueReservation(donor, association, 20);

        releaseService.releaseExpiredReservations();
        assertThat(blockedUntilOf(association)).as("2 non-collectes : pas encore de pénalité").isNull();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(2);

        Instant penaltyTime = clock.instant();
        overdueReservation(donor, association, 10);
        releaseService.releaseExpiredReservations();

        Instant until = penaltyTime.plus(Duration.ofHours(24));
        assertThat(penaltyLines(association)).isEqualTo(1);
        assertThat(pointsOf(association)).isEqualTo(-20);
        assertThat(blockedUntilOf(association)).isCloseTo(until, org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.MILLIS));
        verify(outbox).publish(eq(Topics.ASSOCIATION_BLOCKED), eq(association),
                eq(new AssociationBlocked(association, until, 20)));
        assertThat(noShowService.currentCount(association, clock.instant())).as("compteur remis à zéro").isZero();

        // Le 4e défaut recommence à 1/3, sans nouvelle pénalité
        clock.advance(Duration.ofSeconds(5));
        overdueReservation(donor, association, 1);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(1);
        assertThat(penaltyLines(association)).isEqualTo(1);

        // Levée anticipée par l'admin, puis une seconde levée est refusée
        userBlocks.unblock(association, clock.instant());
        assertThat(blockedUntilOf(association)).isNull();
        assertThatThrownBy(() -> userBlocks.unblock(association, clock.instant()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_NOT_BLOCKED));
        assertThatThrownBy(() -> userBlocks.unblock(donor, clock.instant()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_NOT_FOUND));
    }

    @Test
    @Order(4)
    void a_block_ends_by_itself_without_any_scheduled_task() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        for (int i = 0; i < 3; i++) {
            overdueReservation(donor, association, 10 + i);
        }
        releaseService.releaseExpiredReservations();
        assertThat(userBlocks.listBlocked(clock.instant())).extracting(b -> b.id()).contains(association);

        clock.advance(Duration.ofHours(24).plusSeconds(1)); // aucune tâche : seule l'horloge avance

        assertThat(userBlocks.listBlocked(clock.instant())).extracting(b -> b.id()).doesNotContain(association);
        assertThatThrownBy(() -> userBlocks.unblock(association, clock.instant())).isInstanceOfSatisfying(
                BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_NOT_BLOCKED));
    }

    @Test
    @Order(5)
    void the_third_block_in_90_days_alerts_the_admin_and_does_not_block() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID admin = insertUser("ADMIN");
        UUID association = insertUser("ASSOCIATION");
        insertPenaltyLine(association, clock.instant().minus(Duration.ofDays(60)));
        insertPenaltyLine(association, clock.instant().minus(Duration.ofDays(10)));
        for (int i = 0; i < 3; i++) {
            overdueReservation(donor, association, 10 + i);
        }

        releaseService.releaseExpiredReservations();

        assertThat(blockedUntilOf(association)).isNull();
        assertThat(penaltyLines(association)).isEqualTo(3);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.ADMIN_ALERT), eq(association), data.capture());
        var alert = (AdminAlert) data.getValue();
        assertThat(alert.kind()).isEqualTo(NoShowService.REPEATED_BLOCKS);
        assertThat(alert.blocks()).isEqualTo(3);
        assertThat(alert.windowDays()).isEqualTo(90);
        assertThat(alert.recipientIds()).contains(admin);
    }

    /** Exemple du CDC 6.8, rejoué sur la vraie base : seuls les RELEASED comptent, la pénalité remet le compteur à 0. */
    @Test
    @Order(6)
    void the_cdc_example_counts_only_no_shows_and_restarts_after_the_penalty() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        Instant past = clock.instant().minusSeconds(30);

        // 1. non-collecte : 1/3
        overdueReservation(donor, association, 40);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(1);

        // 2. collecte réussie : reste 1/3 (échéance dépassée mais statut COLLECTED : ne compte pas)
        insertReservation(insertDonation(donor, "COLLECTED"), association, "COLLECTED", past);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(1);

        // 3. annulation volontaire : reste 1/3
        insertReservation(insertDonation(donor, "AVAILABLE"), association, "CANCELLED", past);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(1);

        // 4. non-collecte : 2/3, pas encore de pénalité
        overdueReservation(donor, association, 20);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(2);
        assertThat(penaltyLines(association)).isZero();
        assertThat(blockedUntilOf(association)).isNull();

        // 5. non-collecte : 3/3, pénalité et compteur remis à 0
        overdueReservation(donor, association, 10);
        releaseService.releaseExpiredReservations();
        assertThat(penaltyLines(association)).isEqualTo(1);
        assertThat(pointsOf(association)).isEqualTo(-20);
        assertThat(blockedUntilOf(association)).isNotNull();
        assertThat(noShowService.currentCount(association, clock.instant())).isZero();

        // 6. non-collecte suivante : 1/3, sans nouvelle pénalité
        clock.advance(Duration.ofSeconds(5));
        overdueReservation(donor, association, 1);
        releaseService.releaseExpiredReservations();
        assertThat(noShowService.currentCount(association, clock.instant())).isEqualTo(1);
        assertThat(penaltyLines(association)).isEqualTo(1);
    }
}
