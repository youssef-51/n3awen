package ma.n3awen.core.moderation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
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
 * Signalements sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : un signalement par compte et par don,
 * seules les associations distinctes comptent pour le masquage, et seul un don AVAILABLE est masqué.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReportRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static ReportRepository repository;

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
        repository = new ReportRepository(JdbcClient.create(dataSource));
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void exec(String sql, Object... params) throws Exception {
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private static String scalar(String sql, Object id) throws Exception {
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getString(1);
        }
    }

    private static UUID user(String type) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, ?, 'ACTIVE', 'Compte', ?, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """, id, type, id + "@test.ma");
        return id;
    }

    private static UUID donation(UUID donor, String status) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, 'Couscous', 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                        now() + interval '2 hours', ?)
                """, id, donor, status);
        return id;
    }

    private static boolean report(UUID donation, UUID reporter, String reason) {
        return repository.insert(UUID.randomUUID(), donation, reporter, reason, "commentaire", Instant.now());
    }

    @Test
    void a_second_report_by_the_same_account_on_the_same_donation_is_refused_without_an_error() throws Exception {
        UUID donor = user("DONOR");
        UUID association = user("ASSOCIATION");
        UUID other = user("ASSOCIATION");
        UUID donation = donation(donor, "AVAILABLE");

        assertThat(report(donation, association, "PRODUIT_PERIME")).isTrue();
        assertThat(report(donation, association, "AUTRE")).isFalse();
        assertThat(report(donation, other, "PRODUIT_PERIME")).isTrue(); // un autre compte peut signaler
        assertThat(report(donation(donor, "AVAILABLE"), association, "AUTRE")).isTrue(); // un autre don aussi

        assertThat(scalar("SELECT count(*) FROM reports WHERE donation_id = ?", donation)).isEqualTo("2");
        assertThat(scalar("SELECT status FROM reports WHERE donation_id = ? AND reporter_id = '%s'".formatted(association),
                donation)).isEqualTo("OPEN");
    }

    @Test
    void only_open_reports_from_distinct_associations_count_towards_hiding() throws Exception {
        UUID donor = user("DONOR");
        UUID a1 = user("ASSOCIATION");
        UUID a2 = user("ASSOCIATION");
        UUID a3 = user("ASSOCIATION");
        UUID donation = donation(donor, "AVAILABLE");

        report(donation, donor, "REVENTE_SUSPECTEE"); // le donateur vise l'association : ne compte pas
        assertThat(repository.countOpenByAssociations(donation)).isZero();

        report(donation, a1, "PRODUIT_PERIME");
        report(donation, a2, "PRODUIT_PERIME");
        assertThat(repository.countOpenByAssociations(donation)).isEqualTo(2);

        report(donation, a3, "INFORMATIONS_TROMPEUSES");
        assertThat(repository.countOpenByAssociations(donation)).isEqualTo(3);

        // Un signalement rejeté par l'admin ne compte plus
        exec("UPDATE reports SET status = 'REJECTED' WHERE donation_id = ? AND reporter_id = ?", donation, a3);
        assertThat(repository.countOpenByAssociations(donation)).isEqualTo(2);
    }

    @Test
    void only_an_available_donation_is_hidden() throws Exception {
        UUID donor = user("DONOR");
        UUID available = donation(donor, "AVAILABLE");
        UUID reserved = donation(donor, "RESERVED");
        UUID collected = donation(donor, "COLLECTED");

        assertThat(repository.hideIfAvailable(available, Instant.now())).isTrue();
        assertThat(repository.hideIfAvailable(reserved, Instant.now())).isFalse();
        assertThat(repository.hideIfAvailable(collected, Instant.now())).isFalse();
        assertThat(repository.hideIfAvailable(available, Instant.now())).isFalse(); // déjà masqué

        assertThat(scalar("SELECT status FROM donations WHERE id = ?", available)).isEqualTo("HIDDEN");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", reserved)).isEqualTo("RESERVED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", collected)).isEqualTo("COLLECTED");
    }

    @Test
    void the_reported_donation_is_read_with_its_owner_and_status() throws Exception {
        UUID donor = user("DONOR");
        UUID donation = donation(donor, "RESERVED");

        var found = repository.lockDonation(donation);

        assertThat(found).isPresent();
        assertThat(found.get().donorId()).isEqualTo(donor);
        assertThat(found.get().status()).isEqualTo(DonationStatus.RESERVED);
        assertThat(found.get().title()).isEqualTo("Couscous");
        assertThat(repository.lockDonation(UUID.randomUUID())).isEmpty();
    }
}
