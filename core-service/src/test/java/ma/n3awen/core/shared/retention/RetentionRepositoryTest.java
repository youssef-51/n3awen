package ma.n3awen.core.shared.retention;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Rétention sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon). */
@Testcontainers(disabledWithoutDocker = true)
class RetentionRepositoryTest {

    private static GenericContainer<?> postgres;
    private static JdbcClient jdbc;
    private static RetentionRepository repository;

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

        jdbc = JdbcClient.create(new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test"));
        repository = new RetentionRepository(jdbc);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private void outbox(UUID id, String publishedAgo) {
        String published = publishedAgo == null ? "NULL" : "now() - interval '" + publishedAgo + "'";
        jdbc.sql("INSERT INTO outbox_events (id, aggregate_id, topic, payload, published_at) "
                        + "VALUES (:id, :id, 't', CAST('{}' AS jsonb), " + published + ")")
                .param("id", id).update();
    }

    private long outboxCount(UUID id) {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE id = :id").param("id", id).query(Long.class).single();
    }

    @Test
    void deletes_old_published_outbox_events_only() {
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        UUID pending = UUID.randomUUID();
        outbox(old, "8 days");
        outbox(recent, "1 day");
        outbox(pending, null);

        int deleted = repository.deletePublishedOutboxBefore(Instant.now().minusSeconds(7 * 86400));

        assertThat(deleted).isGreaterThanOrEqualTo(1);
        assertThat(outboxCount(old)).isZero();
        assertThat(outboxCount(recent)).isEqualTo(1);
        assertThat(outboxCount(pending)).as("un événement non publié n'est jamais supprimé").isEqualTo(1);
    }

    private UUID association(String status, String reviewedAgo, String documentKey) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (:id, 'ASSOCIATION', 'ACTIVE', 'Asso', :email, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """).param("id", id).param("email", id + "@test.ma").update();
        String key = documentKey == null ? "NULL" : "'" + documentKey + "'";
        jdbc.sql("INSERT INTO association_profiles (user_id, legal_name, registration_number, document_key, "
                        + "verification_status, reviewed_at) VALUES (:id, 'Asso', :reg, " + key + ", :status, "
                        + "now() - interval '" + reviewedAgo + "')")
                .param("id", id).param("reg", "RC-" + id).param("status", status).update();
        return id;
    }

    private String documentKey(UUID id) {
        return jdbc.sql("SELECT document_key FROM association_profiles WHERE user_id = :id").param("id", id)
                .query(String.class).optional().orElse(null);
    }

    @Test
    void finds_only_the_documents_of_associations_rejected_more_than_the_limit_ago() {
        UUID oldRejected = association("REJECTED", "31 days", "docs/old.pdf");
        UUID recentRejected = association("REJECTED", "5 days", "docs/recent.pdf");
        UUID oldApproved = association("APPROVED", "60 days", "docs/approved.pdf");
        UUID alreadyPurged = association("REJECTED", "90 days", null);

        var found = repository.findRejectedDocumentsBefore(Instant.now().minusSeconds(30 * 86400), 100);

        assertThat(found).extracting(RetentionRepository.RejectedDocument::associationId)
                .contains(oldRejected)
                .doesNotContain(recentRejected, oldApproved, alreadyPurged);
    }

    @Test
    void forgets_the_key_only_of_a_rejected_association_and_only_for_that_key() {
        UUID rejected = association("REJECTED", "40 days", "docs/x.pdf");
        UUID approved = association("APPROVED", "40 days", "docs/y.pdf");

        assertThat(repository.clearDocumentKey(rejected, "docs/other.pdf")).isFalse();
        assertThat(repository.clearDocumentKey(approved, "docs/y.pdf")).isFalse();
        assertThat(repository.clearDocumentKey(rejected, "docs/x.pdf")).isTrue();

        assertThat(documentKey(rejected)).isNull();
        assertThat(documentKey(approved)).isEqualTo("docs/y.pdf");
    }
}
