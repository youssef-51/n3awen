package ma.n3awen.core.donation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * Modification et annulation d'un don sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) :
 * propriété, statuts et champs facultatifs inchangés (US-12).
 */
@Testcontainers(disabledWithoutDocker = true)
class DonationEditRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static DonationEditRepository repository;

    private static final UUID DONOR = UUID.randomUUID();
    private static final UUID OTHER_DONOR = UUID.randomUUID();
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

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
        repository = new DonationEditRepository(JdbcClient.create(dataSource));
        try (Connection c = dataSource.getConnection()) {
            insertUser(c, DONOR, "d@test.ma");
            insertUser(c, OTHER_DONOR, "o@test.ma");
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void insertUser(Connection c, UUID id, String email) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, 'DONOR', 'ACTIVE', 'Donateur', ?, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """)) {
            ps.setObject(1, id);
            ps.setString(2, email);
            ps.executeUpdate();
        }
    }

    private static UUID insertDonation(String status, Instant expireAt) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, description, type, quantity, weight_kg, allergens,
                                            location, expire_at, status, created_at)
                     VALUES (?, ?, 'Couscous', 'Halal', 'PLAT', 20, 10, ARRAY['GLUTEN'],
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             ?, ?, ?)
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, DONOR);
            ps.setObject(3, expireAt.atOffset(java.time.ZoneOffset.UTC));
            ps.setString(4, status);
            // chk_donation_expire exige expire_at > created_at : un don déjà échu doit avoir été créé avant.
            ps.setObject(5, expireAt.minus(1, ChronoUnit.DAYS).atOffset(java.time.ZoneOffset.UTC));
            ps.executeUpdate();
        }
        return id;
    }

    private static String statusOf(UUID id) {
        return JdbcClient.create(dataSource).sql("SELECT status FROM donations WHERE id = :id").param("id", id)
                .query(String.class).single();
    }

    private static Instant inHours(int hours) {
        return NOW.plus(hours, ChronoUnit.HOURS);
    }

    @Test
    void the_owner_updates_an_available_donation_and_omitted_fields_stay_unchanged() throws Exception {
        UUID id = insertDonation("AVAILABLE", inHours(3));

        var updated = repository.update(id, DONOR, "Couscous royal", 30, inHours(5), null, null, null, null, null,
                null, NOW).orElseThrow();

        assertThat(updated.title()).isEqualTo("Couscous royal");
        assertThat(updated.quantity()).isEqualTo(30);
        assertThat(updated.expireAt()).isEqualTo(inHours(5));
        assertThat(updated.type()).isEqualTo("PLAT");                       // inchangé
        assertThat(updated.weightKg()).isEqualByComparingTo(new BigDecimal("10"));
        assertThat(updated.status()).isEqualTo("AVAILABLE");
        var description = JdbcClient.create(dataSource).sql("SELECT description FROM donations WHERE id = :id")
                .param("id", id).query(String.class).single();
        assertThat(description).isEqualTo("Halal");                         // inchangé
    }

    private static String allergensOf(UUID id) {
        return JdbcClient.create(dataSource)
                .sql("SELECT coalesce(array_to_string(allergens, ','), '<null>') FROM donations WHERE id = :id")
                .param("id", id).query(String.class).single();
    }

    @Test
    void an_empty_array_clears_the_allergens_and_null_keeps_them() throws Exception {
        UUID id = insertDonation("AVAILABLE", inHours(3)); // allergènes d'origine : GLUTEN

        repository.update(id, DONOR, "Couscous", 20, inHours(3), null, null, null, null, null, null, NOW)
                .orElseThrow();
        assertThat(allergensOf(id)).isEqualTo("GLUTEN");

        repository.update(id, DONOR, "Couscous", 20, inHours(3), null, null, null, null, "{LAIT,SOJA}", null, NOW)
                .orElseThrow();
        assertThat(allergensOf(id)).isEqualTo("LAIT,SOJA");

        repository.update(id, DONOR, "Couscous", 20, inHours(3), null, null, null, "FROID", "{}", null, NOW)
                .orElseThrow();
        assertThat(allergensOf(id)).isEmpty();
    }

    @Test
    void provided_optional_fields_replace_the_old_values() throws Exception {
        UUID id = insertDonation("AVAILABLE", inHours(3));

        var updated = repository.update(id, DONOR, "Pain", 5, inHours(2), "PAIN", new BigDecimal("2.5"), "Frais",
                "AMBIANT", "{GLUTEN,LAIT}", "photos/p.jpg", NOW).orElseThrow();

        assertThat(updated.type()).isEqualTo("PAIN");
        assertThat(updated.weightKg()).isEqualByComparingTo(new BigDecimal("2.5"));
    }

    @Test
    void another_donor_cannot_update_or_cancel() throws Exception {
        UUID id = insertDonation("AVAILABLE", inHours(3));

        assertThat(repository.update(id, OTHER_DONOR, "Pirate", 1, inHours(2), null, null, null, null, null, null,
                NOW)).isEmpty();
        assertThat(repository.cancel(id, OTHER_DONOR, NOW)).isFalse();
        assertThat(statusOf(id)).isEqualTo("AVAILABLE");
    }

    @Test
    void a_reserved_donation_can_be_neither_updated_nor_cancelled() throws Exception {
        UUID id = insertDonation("RESERVED", inHours(3));

        assertThat(repository.update(id, DONOR, "Titre", 1, inHours(2), null, null, null, null, null, null, NOW))
                .isEmpty();
        assertThat(repository.cancel(id, DONOR, NOW)).isFalse();
        assertThat(statusOf(id)).isEqualTo("RESERVED");
        assertThat(repository.findOwnerAndStatus(id).orElseThrow().status()).isEqualTo("RESERVED");
    }

    @Test
    void a_donation_past_its_deadline_is_not_editable_even_if_the_expiry_job_has_not_run() throws Exception {
        UUID id = insertDonation("AVAILABLE", NOW.minus(1, ChronoUnit.HOURS));

        assertThat(repository.update(id, DONOR, "Titre", 1, inHours(2), null, null, null, null, null, null, NOW))
                .isEmpty();
        assertThat(repository.cancel(id, DONOR, NOW)).isFalse();
    }

    @Test
    void cancel_moves_an_available_donation_to_cancelled_once_and_makes_it_final() throws Exception {
        UUID id = insertDonation("AVAILABLE", inHours(3));

        assertThat(repository.cancel(id, DONOR, NOW)).isTrue();
        assertThat(statusOf(id)).isEqualTo("CANCELLED");
        assertThat(repository.cancel(id, DONOR, NOW)).as("deuxième annulation").isFalse();
        assertThat(repository.update(id, DONOR, "Titre", 1, inHours(2), null, null, null, null, null, null, NOW))
                .as("un don annulé n'est plus modifiable").isEmpty();
    }

    @Test
    void an_unknown_donation_has_no_owner() {
        assertThat(repository.findOwnerAndStatus(UUID.randomUUID())).isEmpty();
    }
}
