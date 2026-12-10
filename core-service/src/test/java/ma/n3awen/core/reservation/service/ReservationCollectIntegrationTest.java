package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.donation.repository.MyDonationsRepository;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.gamification.repository.PointsRepository;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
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
 * Collecte par code sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : définition de terminé de
 * N3W-26, avec une horloge simulée. La réservation passe par le vrai ReservationService pour obtenir un vrai code.
 * Chaque test crée ses propres données : l'ordre d'exécution n'a pas d'importance.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReservationCollectIntegrationTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;

    private static final QrTokenService QR = new QrTokenService("0123456789abcdef0123456789abcdef");
    private static final MutableClock clock = new MutableClock(Instant.now());
    private static OutboxService outbox;
    private static ReservationService reservationService;
    private static ReservationCollectService collectService;
    private static MyDonationsRepository myDonations;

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
        var encoder = new BCryptPasswordEncoder(4);
        var properties = new N3awenProperties(null, null, new N3awenProperties.Reservation(Duration.ofMinutes(15), 3),
                null, null, null, null);
        outbox = mock(OutboxService.class);
        reservationService = new ReservationService(mock(UserService.class), donationState,
                new ReservationRepository(jdbc), outbox, encoder, properties, clock);
        collectService = new ReservationCollectService(new ReservationCollectRepository(jdbc), donationState,
                new PointsService(new PointsRepository(jdbc), outbox), encoder, QR, outbox, clock);
        myDonations = new MyDonationsRepository(jdbc);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    /** Une réservation réelle : donateur, association, don et code à 6 chiffres. */
    private record Scenario(UUID donor, UUID association, UUID donation, UUID reservation, String code) {
    }

    private static Scenario reserve() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(donor);
        var reserved = reservationService.reserve(association, donation, UUID.randomUUID()).reservation();
        return new Scenario(donor, association, donation, reserved.id(), reserved.pickupCode());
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
                     VALUES (?, ?, 'Don', 'PLAT', 10, 12.5,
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

    private static int pointsOf(UUID user) {
        return jdbc.sql("SELECT points FROM users WHERE id = ?").param(user).query((rs, i) -> rs.getInt(1)).single();
    }

    private static java.math.BigDecimal totalKgOf(UUID user) {
        return jdbc.sql("SELECT total_kg FROM users WHERE id = ?").param(user)
                .query((rs, i) -> rs.getBigDecimal(1)).single();
    }

    private static int historyRows(UUID user) {
        return jdbc.sql("SELECT count(*) FROM point_history WHERE user_id = ?").param(user)
                .query((rs, i) -> rs.getInt(1)).single();
    }

    private static int failedAttempts(UUID reservation) {
        return jdbc.sql("SELECT failed_attempts FROM reservations WHERE id = ?").param(reservation)
                .query((rs, i) -> rs.getInt(1)).single();
    }

    /** Le jeton du QR, recalculé comme le fait ReservationQrService à partir des valeurs de la base. */
    private static String qrTokenOf(UUID reservation) {
        var target = new ReservationCollectRepository(jdbc).findForQr(reservation).orElseThrow();
        return QR.issue(target.id(), target.expiresAt(), target.pickupCodeHash());
    }

    private static void assertQrRefused(UUID donor, UUID reservation, String token, ErrorCode expected) {
        assertThatThrownBy(() -> collectService.collect(donor, reservation, null, token))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(expected));
    }

    private static String wrongCodeFor(String code) {
        return "000000".equals(code) ? "111111" : "000000";
    }

    private static void assertRefused(UUID donor, UUID reservation, String code, ErrorCode expected) {
        assertThatThrownBy(() -> collectService.collect(donor, reservation, code))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(expected));
    }

    @Test
    void the_right_code_collects_the_reservation_and_the_donation_then_cannot_be_reused() throws Exception {
        var s = reserve();

        var response = collectService.collect(s.donor(), s.reservation(), s.code());

        assertThat(response.weightKg()).isEqualByComparingTo("12.50");
        assertThat(reservationStatus(s.reservation())).isEqualTo("COLLECTED");
        assertThat(donationStatus(s.donation())).isEqualTo("COLLECTED");
        verify(outbox).publish(eq(Topics.DONATION_COLLECTED), eq(s.donation()), any());
        assertRefused(s.donor(), s.reservation(), s.code(), ErrorCode.RESERVATION_NOT_ACTIVE); // un code ne sert qu'une fois
    }

    @Test
    void the_collection_credits_the_points_and_kilos_once_with_their_history() throws Exception {
        var s = reserve(); // le don pèse 12,5 kg : 125 points au donateur, 62,5 arrondis à 63 pour l'association

        var response = collectService.collect(s.donor(), s.reservation(), s.code());

        assertThat(response.pointsDonor()).isEqualTo(125);
        assertThat(response.pointsAssociation()).isEqualTo(63);
        assertThat(pointsOf(s.donor())).isEqualTo(125);
        assertThat(pointsOf(s.association())).isEqualTo(63);
        assertThat(totalKgOf(s.donor())).isEqualByComparingTo("12.50");
        assertThat(totalKgOf(s.association())).isEqualByComparingTo("12.50");
        assertThat(historyRows(s.donor())).isEqualTo(1);
        assertThat(historyRows(s.association())).isEqualTo(1);
        // Un second essai avec le même code est refusé et ne crédite rien de plus.
        assertRefused(s.donor(), s.reservation(), s.code(), ErrorCode.RESERVATION_NOT_ACTIVE);
        assertThat(pointsOf(s.donor())).isEqualTo(125);
        assertThat(historyRows(s.donor())).isEqualTo(1);
    }

    @Test
    void a_wrong_code_or_an_expired_reservation_credits_nothing() throws Exception {
        var wrong = reserve();
        assertRefused(wrong.donor(), wrong.reservation(), wrongCodeFor(wrong.code()), ErrorCode.INVALID_PICKUP_CODE);
        var expired = reserve();
        clock.advance(Duration.ofMinutes(16));
        assertRefused(expired.donor(), expired.reservation(), expired.code(), ErrorCode.RESERVATION_EXPIRED);

        for (UUID user : new UUID[] {wrong.donor(), wrong.association(), expired.donor(), expired.association()}) {
            assertThat(pointsOf(user)).isZero();
            assertThat(historyRows(user)).isZero();
        }
    }

    @Test
    void five_wrong_codes_lock_the_confirmation_for_five_minutes_even_for_the_right_code() throws Exception {
        var s = reserve();
        String wrong = wrongCodeFor(s.code());

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertRefused(s.donor(), s.reservation(), wrong, ErrorCode.INVALID_PICKUP_CODE);
            assertThat(failedAttempts(s.reservation())).isEqualTo(attempt); // l'essai est bien enregistré
        }
        assertRefused(s.donor(), s.reservation(), wrong, ErrorCode.INVALID_PICKUP_CODE); // 5e : déclenche le blocage

        assertRefused(s.donor(), s.reservation(), s.code(), ErrorCode.PICKUP_CODE_LOCKED); // bloqué, même avec le bon code
        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");

        clock.advance(Duration.ofMinutes(5).plusSeconds(1)); // fin du blocage
        collectService.collect(s.donor(), s.reservation(), s.code());
        assertThat(reservationStatus(s.reservation())).isEqualTo("COLLECTED");
    }

    @Test
    void a_code_after_expiry_is_refused_and_the_donation_stays_reserved() throws Exception {
        var s = reserve();

        clock.advance(Duration.ofMinutes(16)); // TTL de 15 min dépassé

        assertRefused(s.donor(), s.reservation(), s.code(), ErrorCode.RESERVATION_EXPIRED);
        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");
        assertThat(donationStatus(s.donation())).isEqualTo("RESERVED");
        verify(outbox, never()).publish(eq(Topics.DONATION_COLLECTED), eq(s.donation()), any());
    }

    @Test
    void only_the_donor_of_the_donation_can_confirm() throws Exception {
        var s = reserve();

        assertRefused(s.association(), s.reservation(), s.code(), ErrorCode.RESERVATION_NOT_FOUND);
        assertRefused(UUID.randomUUID(), s.reservation(), s.code(), ErrorCode.RESERVATION_NOT_FOUND);
        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");
    }

    @Test
    void my_donations_lists_the_reservation_to_confirm_with_the_association_name() throws Exception {
        var s = reserve();
        UUID untouched = insertDonation(s.donor());

        var list = myDonations.findByDonor(s.donor(), 20, 0);

        assertThat(myDonations.countByDonor(s.donor())).isEqualTo(2);
        var reserved = list.stream().filter(d -> d.id().equals(s.donation())).findFirst().orElseThrow();
        assertThat(reserved.status()).isEqualTo(DonationStatus.RESERVED);
        assertThat(reserved.reservationId()).isEqualTo(s.reservation());
        assertThat(reserved.associationName()).isEqualTo("Compte ASSOCIATION");
        assertThat(reserved.reservationExpiresAt()).isNotNull();
        var available = list.stream().filter(d -> d.id().equals(untouched)).findFirst().orElseThrow();
        assertThat(available.reservationId()).isNull();
        assertThat(available.associationName()).isNull();
    }

    @Test
    void the_qr_token_collects_the_reservation_then_cannot_be_reused() throws Exception {
        var s = reserve();
        String token = qrTokenOf(s.reservation());

        var response = collectService.collect(s.donor(), s.reservation(), null, token);

        assertThat(response.weightKg()).isEqualByComparingTo("12.50");
        assertThat(reservationStatus(s.reservation())).isEqualTo("COLLECTED");
        assertThat(donationStatus(s.donation())).isEqualTo("COLLECTED");
        assertQrRefused(s.donor(), s.reservation(), token, ErrorCode.RESERVATION_NOT_ACTIVE); // usage unique
    }

    @Test
    void a_forged_token_or_the_token_of_another_reservation_is_refused_and_nothing_is_collected() throws Exception {
        var s = reserve();
        var other = reserve();

        assertQrRefused(s.donor(), s.reservation(), s.reservation() + ".forgedsignature", ErrorCode.INVALID_QR_TOKEN);
        assertQrRefused(s.donor(), s.reservation(), qrTokenOf(other.reservation()), ErrorCode.INVALID_QR_TOKEN);

        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");
        assertThat(donationStatus(s.donation())).isEqualTo("RESERVED");
        assertThat(failedAttempts(s.reservation())).isEqualTo(2);
    }

    @Test
    void five_bad_tokens_lock_the_confirmation_and_the_real_qr_is_refused_while_locked() throws Exception {
        var s = reserve();
        for (int i = 0; i < 4; i++) {
            assertQrRefused(s.donor(), s.reservation(), "faux-" + i, ErrorCode.INVALID_QR_TOKEN);
        }
        assertQrRefused(s.donor(), s.reservation(), "faux-4", ErrorCode.INVALID_QR_TOKEN); // 5e : verrou de 5 min

        assertQrRefused(s.donor(), s.reservation(), qrTokenOf(s.reservation()), ErrorCode.PICKUP_CODE_LOCKED);
        assertRefused(s.donor(), s.reservation(), s.code(), ErrorCode.PICKUP_CODE_LOCKED); // le code aussi : même verrou
        assertThat(reservationStatus(s.reservation())).isEqualTo("ACTIVE");
    }

    @Test
    void the_qr_image_is_a_png_for_the_reserving_association_only_while_the_reservation_is_active() throws Exception {
        var s = reserve();
        var qr = new ReservationQrService(new ReservationCollectRepository(jdbc), QR, clock);

        byte[] png = qr.png(s.association(), s.reservation());

        assertThat(png).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        assertThat(qr.png(s.association(), s.reservation())).isEqualTo(png); // même QR à chaque affichage
        assertThatThrownBy(() -> qr.png(UUID.randomUUID(), s.reservation()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.RESERVATION_NOT_FOUND));

        collectService.collect(s.donor(), s.reservation(), s.code());
        assertThatThrownBy(() -> qr.png(s.association(), s.reservation()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.RESERVATION_NOT_ACTIVE));
    }
}
