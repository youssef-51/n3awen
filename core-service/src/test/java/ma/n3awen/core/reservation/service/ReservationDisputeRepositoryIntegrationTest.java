package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.MyReservationsRepository;
import ma.n3awen.core.reservation.repository.ReservationDisputeRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Réclamation « j'étais sur place » (N3W-51) sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) :
 * migration V7, états de la réclamation, passage RELEASED -> COLLECTED et état du don.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReservationDisputeRepositoryIntegrationTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;
    private static ReservationDisputeRepository repository;
    private static DonationStateRepository donations;
    private static MyReservationsRepository myReservations;

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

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
        repository = new ReservationDisputeRepository(jdbc);
        donations = new DonationStateRepository(jdbc);
        myReservations = new MyReservationsRepository(jdbc);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertUser(String type, String name) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, name);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    private static UUID insertDonation(UUID donor, String title, String status) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, ?, 'PLAT', 10, 12.5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + interval '2 hours', ?, now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setString(3, title);
            ps.setString(4, status);
            ps.executeUpdate();
        }
        return id;
    }

    /** Réservation libérée : réservée il y a 2 h, échue il y a 105 minutes. */
    private static UUID insertReleased(UUID donation, UUID association) throws Exception {
        UUID id = UUID.randomUUID();
        OffsetDateTime reservedAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(2);
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status,
                                               pickup_code_hash, reserved_at, expires_at)
                     VALUES (?, ?, ?, ?, 'RELEASED', 'x', ?, ?)
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donation);
            ps.setObject(3, association);
            ps.setObject(4, UUID.randomUUID());
            ps.setObject(5, reservedAt);
            ps.setObject(6, reservedAt.plusMinutes(15));
            ps.executeUpdate();
        }
        return id;
    }

    private static String donationStatus(UUID donation) {
        return jdbc.sql("SELECT status FROM donations WHERE id = ?").param(donation)
                .query((rs, i) -> rs.getString(1)).single();
    }

    @Test
    void a_reservation_never_disputed_has_no_dispute_status() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID association = insertUser("ASSOCIATION", "Al Amal");
        UUID reservation = insertReleased(insertDonation(donor, "Pain", "AVAILABLE"), association);

        var target = repository.findForUpdate(reservation).orElseThrow();

        assertThat(target.disputeStatus()).isNull();
        assertThat(target.status()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(target.donorId()).isEqualTo(donor);
        assertThat(target.associationName()).isEqualTo("Al Amal");
        assertThat(target.donationTitle()).isEqualTo("Pain");
        assertThat(repository.findForUpdate(UUID.randomUUID())).isEmpty();
    }

    @Test
    void a_dispute_is_pending_until_it_is_decided_and_is_listed_for_admins() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID association = insertUser("ASSOCIATION", "Al Amal");
        UUID reservation = insertReleased(insertDonation(donor, "Pain", "AVAILABLE"), association);
        long before = repository.countPending();

        repository.markDisputed(reservation, "Nous étions là", NOW);

        var target = repository.findForUpdate(reservation).orElseThrow();
        assertThat(target.disputeStatus()).isEqualTo("PENDING");
        assertThat(target.disputeReason()).isEqualTo("Nous étions là");
        assertThat(repository.countPending()).isEqualTo(before + 1);
        assertThat(repository.listPending(50, 0)).anySatisfy(d -> {
            assertThat(d.reservationId()).isEqualTo(reservation);
            assertThat(d.donorName()).isEqualTo("Boulangerie");
            assertThat(d.associationName()).isEqualTo("Al Amal");
            assertThat(d.reason()).isEqualTo("Nous étions là");
        });
        assertThat(myReservations.findByAssociation(association, 10, 0).get(0).disputeStatus())
                .isEqualTo("PENDING");
    }

    @Test
    void acceptance_makes_the_reservation_collected_and_leaves_the_pending_list() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID association = insertUser("ASSOCIATION", "Al Amal");
        UUID reservation = insertReleased(insertDonation(donor, "Pain", "AVAILABLE"), association);
        repository.markDisputed(reservation, null, NOW);

        repository.markAccepted(reservation, "DONOR", NOW);

        var target = repository.findForUpdate(reservation).orElseThrow();
        assertThat(target.status()).isEqualTo(ReservationStatus.COLLECTED);
        assertThat(target.disputeStatus()).isEqualTo("ACCEPTED");
        var row = myReservations.findByAssociation(association, 10, 0).get(0);
        assertThat(row.status()).isEqualTo(ReservationStatus.COLLECTED);
        assertThat(row.collectedAt()).isEqualTo(NOW);
        assertThat(repository.listPending(50, 0)).noneMatch(d -> d.reservationId().equals(reservation));
    }

    @Test
    void refusal_keeps_the_reservation_released() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID association = insertUser("ASSOCIATION", "Al Amal");
        UUID reservation = insertReleased(insertDonation(donor, "Pain", "AVAILABLE"), association);
        repository.markDisputed(reservation, null, NOW);

        repository.markRejected(reservation, "ADMIN", NOW);

        var target = repository.findForUpdate(reservation).orElseThrow();
        assertThat(target.status()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(target.disputeStatus()).isEqualTo("REJECTED");
        assertThat(repository.listPending(50, 0)).noneMatch(d -> d.reservationId().equals(reservation));
    }

    @Test
    void a_donation_back_online_or_expired_becomes_collected() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID available = insertDonation(donor, "Pain", "AVAILABLE");
        UUID expired = insertDonation(donor, "Couscous", "EXPIRED");

        assertThat(donations.markCollectedAfterDispute(available, NOW)).isTrue();
        assertThat(donations.markCollectedAfterDispute(expired, NOW)).isTrue();

        assertThat(donationStatus(available)).isEqualTo("COLLECTED");
        assertThat(donationStatus(expired)).isEqualTo("COLLECTED");
    }

    @Test
    void a_donation_taken_by_someone_else_or_cancelled_is_left_alone() throws Exception {
        UUID donor = insertUser("DONOR", "Boulangerie");
        UUID reserved = insertDonation(donor, "Pain", "RESERVED");
        UUID collected = insertDonation(donor, "Couscous", "COLLECTED");
        UUID cancelled = insertDonation(donor, "Tajine", "CANCELLED");

        assertThat(donations.markCollectedAfterDispute(reserved, NOW)).isFalse();
        assertThat(donations.markCollectedAfterDispute(collected, NOW)).isFalse();
        assertThat(donations.markCollectedAfterDispute(cancelled, NOW)).isFalse();

        assertThat(donationStatus(reserved)).isEqualTo("RESERVED");
        assertThat(donationStatus(cancelled)).isEqualTo("CANCELLED");
    }
}
