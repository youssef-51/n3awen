package ma.n3awen.core.moderation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.model.ReportStatus;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/** File de modération sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon). */
@Testcontainers(disabledWithoutDocker = true)
class AdminReportRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static AdminReportRepository reports;
    private static DonationModerationRepository donations;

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
        var jdbc = JdbcClient.create(dataSource);
        reports = new AdminReportRepository(jdbc);
        donations = new DonationModerationRepository(jdbc);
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

    private static UUID user(String type, String name) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """, id, type, name, id + "@test.ma");
        return id;
    }

    private static UUID donation(UUID donor, String title, String status) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, ?, 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                        now() + interval '2 hours', ?)
                """, id, donor, title, status);
        return id;
    }

    private static UUID report(UUID donation, UUID reporter, Instant createdAt) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO reports (id, donation_id, reporter_id, reason, comment, status, created_at)
                VALUES (?, ?, ?, 'PRODUIT_PERIME', 'Odeur suspecte', 'OPEN', ?)
                """, id, donation, reporter, java.sql.Timestamp.from(createdAt));
        return id;
    }

    @Test
    void the_queue_lists_open_reports_oldest_first_with_the_donation_and_the_reporter() throws Exception {
        UUID donor = user("DONOR", "Donateur");
        UUID association = user("ASSOCIATION", "Association Al Amal");
        UUID d = donation(donor, "Tajine du soir", "AVAILABLE");
        UUID older = report(d, association, Instant.parse("2026-12-01T10:00:00Z"));
        UUID other = user("ASSOCIATION", "Association Nour");
        UUID newer = report(d, other, Instant.parse("2026-12-02T10:00:00Z"));

        var open = reports.search(ReportStatus.OPEN, 1000, 0).stream()
                .filter(r -> r.donationId().equals(d)).toList();

        assertThat(open).extracting(r -> r.id()).containsExactly(older, newer);
        var first = open.get(0);
        assertThat(first.donationTitle()).isEqualTo("Tajine du soir");
        assertThat(first.donationStatus()).isEqualTo(DonationStatus.AVAILABLE);
        assertThat(first.reporterName()).isEqualTo("Association Al Amal");
        assertThat(first.comment()).isEqualTo("Odeur suspecte");
    }

    @Test
    void resolving_the_open_reports_of_a_donation_leaves_the_others_alone() throws Exception {
        UUID donor = user("DONOR", "Donateur");
        UUID a1 = user("ASSOCIATION", "A1");
        UUID a2 = user("ASSOCIATION", "A2");
        UUID target = donation(donor, "Cible", "HIDDEN");
        UUID untouched = donation(donor, "Autre", "AVAILABLE");
        UUID r1 = report(target, a1, Instant.now());
        UUID r2 = report(target, a2, Instant.now());
        UUID r3 = report(untouched, a1, Instant.now());
        reports.setStatus(r2, ReportStatus.ACCEPTED);

        var resolved = reports.resolveOpenForDonation(target, ReportStatus.REJECTED);

        assertThat(resolved).extracting(r -> r.id()).containsExactly(r1); // r2 était déjà traité
        assertThat(resolved.get(0).reporterId()).isEqualTo(a1);
        assertThat(scalar("SELECT status FROM reports WHERE id = ?", r1)).isEqualTo("REJECTED");
        assertThat(scalar("SELECT status FROM reports WHERE id = ?", r2)).isEqualTo("ACCEPTED");
        assertThat(scalar("SELECT status FROM reports WHERE id = ?", r3)).isEqualTo("OPEN");
    }

    @Test
    void a_report_is_read_under_lock_with_its_donation_and_its_reporter() throws Exception {
        UUID donor = user("DONOR", "Donateur");
        UUID association = user("ASSOCIATION", "A");
        UUID d = donation(donor, "Tajine", "AVAILABLE");
        UUID r = report(d, association, Instant.now());

        var locked = reports.lockReport(r).orElseThrow();
        assertThat(locked.status()).isEqualTo(ReportStatus.OPEN);
        assertThat(locked.donationId()).isEqualTo(d);
        assertThat(locked.donationTitle()).isEqualTo("Tajine");
        assertThat(locked.reporterId()).isEqualTo(association);
        assertThat(locked.reporterType()).isEqualTo(ma.n3awen.core.user.model.UserType.ASSOCIATION);
        assertThat(reports.lockReport(UUID.randomUUID())).isEmpty();
    }

    @Test
    void a_donation_is_read_with_its_position_and_its_status_changes() throws Exception {
        UUID donor = user("DONOR", "Donateur");
        UUID d = donation(donor, "Couscous", "HIDDEN");

        var found = donations.lock(d).orElseThrow();
        assertThat(found.donorId()).isEqualTo(donor);
        assertThat(found.status()).isEqualTo(DonationStatus.HIDDEN);
        assertThat(found.title()).isEqualTo("Couscous");
        assertThat(found.lat()).isEqualTo(31.6258, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(found.lng()).isEqualTo(-7.9891, org.assertj.core.data.Offset.offset(0.0001));

        donations.setStatus(d, DonationStatus.AVAILABLE, Instant.now());
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", d)).isEqualTo("AVAILABLE");
        assertThat(donations.lock(UUID.randomUUID())).isEmpty();
    }
}
