package ma.n3awen.core.donation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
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
 * Détail d'un don sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) :
 * distance, téléphone du donateur visible seulement pour l'association qui a réservé.
 */
@Testcontainers(disabledWithoutDocker = true)
class DonationDetailRepositoryTest {

    private static final double LAT = 31.63;
    private static final double LNG = -8.0;
    /** 1° de latitude ≈ 111,19 km. */
    private static final double KM_IN_DEGREES = 1 / 111.19;

    private static GenericContainer<?> postgres;
    private static DonationDetailRepository repository;

    private static final UUID DONOR = UUID.randomUUID();
    private static final UUID ASSO_WITH_RESERVATION = UUID.randomUUID();
    private static final UUID ASSO_OTHER = UUID.randomUUID();
    private static final UUID DONATION = UUID.randomUUID();

    @BeforeAll
    static void start() throws Exception {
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

        var dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");
        repository = new DonationDetailRepository(JdbcClient.create(dataSource));

        try (Connection c = dataSource.getConnection()) {
            insertUser(c, DONOR, "DONOR", "Restaurant Médina", "d@test.ma", "+212600000001", LAT, LNG);
            // Les associations sont enregistrées à 2 km au nord du don
            insertUser(c, ASSO_WITH_RESERVATION, "ASSOCIATION", "Asso A", "a@test.ma", null, LAT + 2 * KM_IN_DEGREES, LNG);
            insertUser(c, ASSO_OTHER, "ASSOCIATION", "Asso B", "b@test.ma", null, LAT + 2 * KM_IN_DEGREES, LNG);
            insertDonation(c);
            insertReservation(c, ASSO_WITH_RESERVATION, "ACTIVE");
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void insertUser(Connection c, UUID id, String type, String name, String email, String phone,
                                   double lat, double lng) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, phone, password_hash, location)
                VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, ?, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326) AS public.geography))
                """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, name);
            ps.setString(4, email);
            ps.setString(5, phone);
            ps.setDouble(6, lng);
            ps.setDouble(7, lat);
            ps.executeUpdate();
        }
    }

    private static void insertDonation(Connection c) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, allergens, location, expire_at, status)
                VALUES (?, ?, 'Couscous', 'PLAT', 20, 10, ARRAY['GLUTEN'],
                        CAST(public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326) AS public.geography),
                        now() + interval '3 hours', 'RESERVED')
                """)) {
            ps.setObject(1, DONATION);
            ps.setObject(2, DONOR);
            ps.setDouble(3, LNG);
            ps.setDouble(4, LAT);
            ps.executeUpdate();
        }
    }

    private static void insertReservation(Connection c, UUID association, String status) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status, pickup_code_hash,
                                          reserved_at, expires_at)
                VALUES (?, ?, ?, ?, ?, 'x', ?, ?)
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, DONATION);
            ps.setObject(3, association);
            ps.setObject(4, UUID.randomUUID());
            ps.setString(5, status);
            ps.setObject(6, OffsetDateTime.now());
            ps.setObject(7, OffsetDateTime.now().plusMinutes(15));
            ps.executeUpdate();
        }
    }

    @Test
    void donor_phone_is_returned_only_to_the_association_holding_the_reservation() {
        var mine = repository.find(DONATION, ASSO_WITH_RESERVATION, null, null).orElseThrow().detail();
        var other = repository.find(DONATION, ASSO_OTHER, null, null).orElseThrow().detail();

        assertThat(mine.reservedByMe()).isTrue();
        assertThat(mine.donorPhone()).isEqualTo("+212600000001");
        assertThat(other.reservedByMe()).isFalse();
        assertThat(other.donorPhone()).isNull();
        assertThat(other.donorName()).isEqualTo("Restaurant Médina");
        assertThat(other.status()).isEqualTo(DonationStatus.RESERVED);
        assertThat(other.allergens()).containsExactly("GLUTEN");
    }

    @Test
    void distance_defaults_to_the_account_location() {
        var detail = repository.find(DONATION, ASSO_OTHER, null, null).orElseThrow().detail();

        assertThat(detail.distanceKm()).isBetween(1.95, 2.05);
    }

    @Test
    void distance_uses_the_given_position_when_provided() {
        var detail = repository.find(DONATION, ASSO_OTHER, LAT + 5 * KM_IN_DEGREES, LNG).orElseThrow().detail();

        assertThat(detail.distanceKm()).isBetween(4.95, 5.05);
    }

    @Test
    void unknown_donation_returns_empty_and_exposes_the_donor_id() {
        assertThat(repository.find(UUID.randomUUID(), ASSO_OTHER, null, null)).isEmpty();
        assertThat(repository.find(DONATION, ASSO_OTHER, null, null).orElseThrow().donorId()).isEqualTo(DONOR);
    }
}
