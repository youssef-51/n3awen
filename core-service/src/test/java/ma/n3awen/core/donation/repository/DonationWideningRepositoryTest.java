package ma.n3awen.core.donation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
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
 * Élargissement du rayon sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : seuls les dons AVAILABLE
 * publiés depuis assez longtemps et non expirés sont élargis, une seule fois, avec l'ancien rayon et la position.
 */
@Testcontainers(disabledWithoutDocker = true)
class DonationWideningRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static DonationWideningRepository repository;
    private static UUID donor;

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
        repository = new DonationWideningRepository(JdbcClient.create(dataSource));

        donor = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, 'DONOR', 'ACTIVE', 'Donateur', 'd@test.ma', TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, donor);
            ps.executeUpdate();
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertDonation(String status, int radiusKm, int createdMinutesAgo, int expiresInMinutes)
            throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at,
                                            status, radius_km, created_at)
                     VALUES (?, ?, 'Couscous', 'PLAT', 10, 5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                             now() + CAST(? AS interval), ?, ?, now() - CAST(? AS interval))
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setString(3, expiresInMinutes + " minutes");
            ps.setString(4, status);
            ps.setInt(5, radiusKm);
            ps.setString(6, createdMinutesAgo + " minutes");
            ps.executeUpdate();
        }
        return id;
    }

    private static int radiusOf(UUID id) throws Exception {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT radius_km FROM donations WHERE id = ?")) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getInt(1);
        }
    }

    private static java.util.List<DonationWideningRepository.Widened> widen() {
        Instant now = Instant.now();
        return repository.widenDue(now, now.minusSeconds(600), 10, 100);
    }

    @Test
    void an_unreserved_donation_older_than_ten_minutes_is_widened_with_its_old_radius_and_position() throws Exception {
        UUID due = insertDonation("AVAILABLE", 5, 11, 120);

        var widened = widen().stream().filter(w -> w.donationId().equals(due)).toList();

        assertThat(widened).hasSize(1);
        var w = widened.get(0);
        assertThat(w.previousRadiusKm()).isEqualTo(5);
        assertThat(w.title()).isEqualTo("Couscous");
        assertThat(w.type()).isEqualTo("PLAT");
        assertThat(w.weightKg()).isEqualByComparingTo("5");
        assertThat(w.lat()).isEqualTo(31.6258, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(w.lng()).isEqualTo(-7.9891, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(w.expireAt()).isAfter(Instant.now());
        assertThat(radiusOf(due)).isEqualTo(10);
    }

    @Test
    void a_donation_is_widened_only_once() throws Exception {
        UUID id = insertDonation("AVAILABLE", 5, 30, 120);

        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).contains(id);
        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).doesNotContain(id);
        assertThat(radiusOf(id)).isEqualTo(10);
    }

    @Test
    void a_donation_published_less_than_ten_minutes_ago_is_left_alone() throws Exception {
        UUID recent = insertDonation("AVAILABLE", 5, 5, 120);

        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).doesNotContain(recent);
        assertThat(radiusOf(recent)).isEqualTo(5);
    }

    @Test
    void reserved_expired_or_cancelled_donations_are_left_alone() throws Exception {
        UUID reserved = insertDonation("RESERVED", 5, 30, 120);
        UUID overdue = insertDonation("AVAILABLE", 5, 30, -1);
        UUID cancelled = insertDonation("CANCELLED", 5, 30, 120);
        UUID collected = insertDonation("COLLECTED", 5, 30, 120);

        var ids = widen().stream().map(DonationWideningRepository.Widened::donationId).toList();

        assertThat(ids).doesNotContain(reserved, overdue, cancelled, collected);
        assertThat(radiusOf(reserved)).isEqualTo(5);
        assertThat(radiusOf(overdue)).isEqualTo(5);
    }

    @Test
    void a_donation_released_after_a_no_show_is_widened_once_it_is_available_again() throws Exception {
        UUID id = insertDonation("RESERVED", 5, 40, 120);
        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).doesNotContain(id);

        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE donations SET status = 'AVAILABLE' WHERE id = ?")) {
            ps.setObject(1, id);
            ps.executeUpdate();
        }

        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).contains(id);
    }

    @Test
    void a_donation_already_at_a_larger_radius_is_not_touched() throws Exception {
        UUID id = insertDonation("AVAILABLE", 10, 30, 120);

        assertThat(widen()).extracting(DonationWideningRepository.Widened::donationId).doesNotContain(id);
        assertThat(radiusOf(id)).isEqualTo(10);
    }
}
