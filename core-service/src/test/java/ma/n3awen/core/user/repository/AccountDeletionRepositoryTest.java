package ma.n3awen.core.user.repository;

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
 * Anonymisation sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : plus aucune donnée personnelle,
 * mais l'historique (dons, réservations, points) reste en place et l'adresse email redevient utilisable.
 */
@Testcontainers(disabledWithoutDocker = true)
class AccountDeletionRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static AccountDeletionRepository repository;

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
        repository = new AccountDeletionRepository(JdbcClient.create(dataSource));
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

    private static UUID user(String type, String email) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO users (id, type, status, name, email, email_verified, phone, password_hash, quartier,
                                   address, photo_key, geolocation_consent_at, location)
                VALUES (?, ?, 'ACTIVE', 'Fatima Zahra', ?, TRUE, '0600000000', 'hash', 'Guéliz', 'Rue 1',
                        'profiles/photo.jpg', now(),
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """, id, type, email);
        return id;
    }

    @Test
    void a_donor_is_anonymized_but_his_history_stays() throws Exception {
        UUID donor = user("DONOR", "donor-del@test.ma");
        UUID association = user("ASSOCIATION", "asso-del-other@test.ma");
        UUID donation = UUID.randomUUID();
        exec("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, 'Couscous', 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                        now() + interval '1 hour', 'COLLECTED')
                """, donation, donor);
        exec("INSERT INTO point_history (id, user_id, points, reason, donation_id, created_at) VALUES (?, ?, 10, 'COLLECTED_DONOR', ?, now())",
                UUID.randomUUID(), donor, donation);
        exec("INSERT INTO refresh_tokens (id, user_id, token_hash, expires_at, created_at) VALUES (?, ?, 'h1', now() + interval '1 day', now())",
                UUID.randomUUID(), donor);
        exec("INSERT INTO email_verification_tokens (id, user_id, token_hash, expires_at, created_at) VALUES (?, ?, 'h2', now() + interval '1 day', now())",
                UUID.randomUUID(), donor);

        var files = repository.anonymize(donor, Instant.now());

        assertThat(files).isPresent();
        assertThat(files.get().photoKey()).isEqualTo("profiles/photo.jpg");
        assertThat(files.get().documentKey()).isNull();
        assertThat(scalar("SELECT status FROM users WHERE id = ?", donor)).isEqualTo("DELETED");
        assertThat(scalar("SELECT name FROM users WHERE id = ?", donor)).isEqualTo("Compte supprimé");
        assertThat(scalar("SELECT email FROM users WHERE id = ?", donor))
                .isEqualTo("deleted-" + donor + "@deleted.invalid");
        for (String column : new String[] {"phone", "quartier", "address", "photo_key", "geolocation_consent_at"}) {
            assertThat(scalar("SELECT " + column + " FROM users WHERE id = ?", donor)).as(column).isNull();
        }
        assertThat(scalar("SELECT count(*) FROM refresh_tokens WHERE user_id = ?", donor)).isEqualTo("0");
        assertThat(scalar("SELECT count(*) FROM email_verification_tokens WHERE user_id = ?", donor)).isEqualTo("0");
        // L'historique reste, rattaché à un compte sans nom
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", donation)).isEqualTo("COLLECTED");
        assertThat(scalar("SELECT count(*) FROM point_history WHERE user_id = ?", donor)).isEqualTo("1");
        // L'adresse d'origine est libre : on peut se réinscrire avec
        user("DONOR", "donor-del@test.ma");
        assertThat(association).isNotNull();
    }

    @Test
    void an_association_loses_its_dossier_data_and_its_registration_number_becomes_free() throws Exception {
        UUID association = user("ASSOCIATION", "asso-del@test.ma");
        exec("""
                INSERT INTO association_profiles (user_id, legal_name, registration_number, registration_date,
                                                  document_key, manager_name, manager_phone, distribution_address,
                                                  verification_status, rejection_reason)
                VALUES (?, 'Association Al Amal', 'REC-16', DATE '2020-01-01', 'verification/k.pdf', 'Fatima', '0611',
                        'Rue 2', 'APPROVED', 'ancien motif')
                """, association);

        var files = repository.anonymize(association, Instant.now());

        assertThat(files.orElseThrow().documentKey()).isEqualTo("verification/k.pdf");
        assertThat(scalar("SELECT legal_name FROM association_profiles WHERE user_id = ?", association))
                .isEqualTo("Association supprimée");
        assertThat(scalar("SELECT registration_number FROM association_profiles WHERE user_id = ?", association))
                .isEqualTo("DELETED-" + association);
        for (String column : new String[] {"document_key", "manager_name", "manager_phone", "distribution_address",
                "registration_date", "rejection_reason"}) {
            assertThat(scalar("SELECT " + column + " FROM association_profiles WHERE user_id = ?", association))
                    .as(column).isNull();
        }
    }

    @Test
    void a_reporters_free_text_comment_is_erased() throws Exception {
        UUID reporter = user("ASSOCIATION", "reporter-del@test.ma");
        UUID donor = user("DONOR", "donor-reported@test.ma");
        UUID donation = UUID.randomUUID();
        exec("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, 'Couscous', 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                        now() + interval '1 hour', 'AVAILABLE')
                """, donation, donor);
        UUID report = UUID.randomUUID();
        exec("INSERT INTO reports (id, donation_id, reporter_id, reason, comment) VALUES (?, ?, ?, 'SPAM', 'Il m''a menacé, mon numéro 0600')",
                report, donation, reporter);

        repository.anonymize(reporter, Instant.now());

        assertThat(scalar("SELECT comment FROM reports WHERE id = ?", report)).isNull();
        assertThat(scalar("SELECT reason FROM reports WHERE id = ?", report)).isEqualTo("SPAM");
    }

    @Test
    void an_unknown_account_is_left_alone() {
        assertThat(repository.anonymize(UUID.randomUUID(), Instant.now())).isEmpty();
    }
}
