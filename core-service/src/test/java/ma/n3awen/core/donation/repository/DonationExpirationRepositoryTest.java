package ma.n3awen.core.donation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Expiration sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : seuls les dons AVAILABLE dont
 * l'heure limite est passée expirent ; un don RESERVED garde son statut ; l'heure est passée en paramètre.
 */
@Testcontainers(disabledWithoutDocker = true)
/** Les deux tests partagent la base : le second avance l'heure et expire le reste, il passe donc après le premier. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DonationExpirationRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static DonationExpirationRepository repository;

    private static final UUID DONOR = UUID.randomUUID();
    private static final UUID OVERDUE_AVAILABLE = UUID.randomUUID();
    private static final UUID OVERDUE_RESERVED = UUID.randomUUID();
    private static final UUID FUTURE_AVAILABLE = UUID.randomUUID();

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

        dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");
        repository = new DonationExpirationRepository(JdbcClient.create(dataSource));

        try (Connection c = dataSource.getConnection()) {
            insertDonor(c);
            insertDonation(c, OVERDUE_AVAILABLE, "AVAILABLE", "-1 hour");
            insertDonation(c, OVERDUE_RESERVED, "RESERVED", "-1 hour");
            insertDonation(c, FUTURE_AVAILABLE, "AVAILABLE", "+2 hours");
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void insertDonor(Connection c) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, 'DONOR', 'ACTIVE', 'Donateur', 'd@test.ma', TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """)) {
            ps.setObject(1, DONOR);
            ps.executeUpdate();
        }
    }

    /** created_at 5 h avant maintenant pour respecter chk_donation_expire (expire_at > created_at). */
    private static void insertDonation(Connection c, UUID id, String status, String expireOffset) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                VALUES (?, ?, 'Don', 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                        now() + CAST(? AS interval), ?, now() - interval '5 hours')
                """)) {
            ps.setObject(1, id);
            ps.setObject(2, DONOR);
            ps.setString(3, expireOffset);
            ps.setString(4, status);
            ps.executeUpdate();
        }
    }

    private static String statusOf(UUID id) throws Exception {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT status FROM donations WHERE id = ?")) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getString(1);
        }
    }

    @Test
    @Order(1)
    void expires_only_available_donations_past_their_deadline_then_is_idempotent() throws Exception {
        var expired = repository.expireOverdue(Instant.now(), 100);

        assertThat(expired).extracting(DonationExpirationRepository.Expired::donationId)
                .containsExactly(OVERDUE_AVAILABLE);
        assertThat(expired.get(0).donorId()).isEqualTo(DONOR);
        assertThat(statusOf(OVERDUE_AVAILABLE)).isEqualTo("EXPIRED");
        assertThat(statusOf(OVERDUE_RESERVED)).isEqualTo("RESERVED"); // réservation en cours : on n'y touche pas
        assertThat(statusOf(FUTURE_AVAILABLE)).isEqualTo("AVAILABLE");
        assertThat(repository.expireOverdue(Instant.now(), 100)).isEmpty(); // pas de second événement
    }

    @Test
    @Order(2)
    void a_simulated_later_time_expires_the_remaining_available_donation() throws Exception {
        var expired = repository.expireOverdue(Instant.now().plusSeconds(4 * 3600), 100);

        assertThat(expired).extracting(DonationExpirationRepository.Expired::donationId)
                .contains(FUTURE_AVAILABLE);
        assertThat(statusOf(FUTURE_AVAILABLE)).isEqualTo("EXPIRED");
        assertThat(statusOf(OVERDUE_RESERVED)).isEqualTo("RESERVED");
    }
}
