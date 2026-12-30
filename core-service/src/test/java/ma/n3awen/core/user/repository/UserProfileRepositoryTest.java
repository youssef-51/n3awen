package ma.n3awen.core.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.VerificationStatus;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Profil sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : champs partiels, consentement, photo. */
@Testcontainers(disabledWithoutDocker = true)
class UserProfileRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static UserProfileRepository repository;

    private static final UUID DONOR = UUID.randomUUID();
    private static final UUID ASSOCIATION = UUID.randomUUID();
    private static final Instant T1 = Instant.parse("2026-12-06T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-07T10:00:00Z");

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
        repository = new UserProfileRepository(JdbcClient.create(dataSource));
        try (Connection c = dataSource.getConnection()) {
            user(c, DONOR, "DONOR", "Alice");
            user(c, ASSOCIATION, "ASSOCIATION", "Asso");
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO association_profiles (user_id, legal_name, registration_number, verification_status)
                    VALUES (?, 'Asso', 'RC-1', 'MORE_INFO')
                    """)) {
                ps.setObject(1, ASSOCIATION);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO user_badges (user_id, badge_code) VALUES (?, 'HERO')")) {
                ps.setObject(1, DONOR);
                ps.executeUpdate();
            }
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void user(Connection c, UUID id, String type, String name) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, phone, password_hash, quartier, location, locale)
                VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, '+212611111111', 'x', 'Guéliz',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography), 'fr')
                """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, name);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
    }

    @Test
    void find_returns_the_profile_with_position_badges_and_no_photo_nor_consent_by_default() {
        var profile = repository.find(DONOR).orElseThrow();

        assertThat(profile.name()).isEqualTo("Alice");
        assertThat(profile.email()).isEqualTo(DONOR + "@test.ma");
        assertThat(profile.phone()).isEqualTo("+212611111111");
        assertThat(profile.quartier()).isEqualTo("Guéliz");
        assertThat(profile.latitude()).isEqualTo(31.63, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(profile.longitude()).isEqualTo(-8.0, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(profile.locale()).isEqualTo("fr");
        assertThat(profile.badges()).containsExactly("HERO");
        assertThat(profile.earnedBadges()).hasSize(1);
        var hero = profile.earnedBadges().get(0);
        assertThat(hero.code()).isEqualTo("HERO");
        assertThat(hero.name()).isEqualTo("Héros Anti-Gaspillage");
        assertThat(hero.thresholdKg()).isEqualTo(100);
        assertThat(hero.earnedAt()).isNotNull();
        assertThat(profile.photoUrl()).isNull();
        assertThat(profile.geolocationConsent()).isFalse();
        assertThat(profile.verificationStatus()).isNull();
    }

    @Test
    void an_association_profile_carries_its_verification_status() {
        assertThat(repository.find(ASSOCIATION).orElseThrow().verificationStatus()).isEqualTo(VerificationStatus.MORE_INFO);
    }

    @Test
    void a_donor_category_can_be_set_and_is_read_back_but_only_for_a_donor() {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, id, "DONOR", "Boulanger");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        assertThat(repository.find(id).orElseThrow().donorCategory()).isNull();

        assertThat(repository.updateDonorCategory(id, "BOULANGERIE", T1)).isTrue();
        assertThat(repository.find(id).orElseThrow().donorCategory()).isEqualTo(DonorCategory.BOULANGERIE);

        assertThat(repository.updateDonorCategory(ASSOCIATION, "HOTEL", T1)).isFalse();
        assertThat(repository.find(ASSOCIATION).orElseThrow().donorCategory()).isNull();
    }

    @Test
    void an_unknown_account_is_absent_and_cannot_be_updated() {
        UUID unknown = UUID.randomUUID();

        assertThat(repository.find(unknown)).isEmpty();
        assertThat(repository.update(unknown, "X", null, null, null, null, null, false, null, T1)).isFalse();
    }

    @Test
    void a_partial_update_changes_only_the_given_fields() {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, id, "DONOR", "Bob");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        assertThat(repository.update(id, "Bob B", null, null, "Rue 5", "ar", null, false, null, T1)).isTrue();

        var profile = repository.find(id).orElseThrow();
        assertThat(profile.name()).isEqualTo("Bob B");
        assertThat(profile.address()).isEqualTo("Rue 5");
        assertThat(profile.locale()).isEqualTo("ar");
        assertThat(profile.phone()).as("inchangé").isEqualTo("+212611111111");
        assertThat(profile.quartier()).as("inchangé").isEqualTo("Guéliz");
        assertThat(profile.email()).as("l'email ne change jamais").isEqualTo(id + "@test.ma");
        assertThat(profile.type().name()).isEqualTo("DONOR");
    }

    @Test
    void an_empty_string_clears_phone_quartier_and_address() {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, id, "DONOR", "Eli");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        repository.update(id, null, null, null, "Rue 1", null, null, false, null, T1);

        repository.update(id, null, "", "", "", null, null, false, null, T2);

        var profile = repository.find(id).orElseThrow();
        assertThat(profile.phone()).isNull();
        assertThat(profile.quartier()).isNull();
        assertThat(profile.address()).isNull();
        assertThat(profile.name()).isEqualTo("Eli");
    }

    @Test
    void the_geolocation_consent_keeps_its_first_date_and_can_be_withdrawn() {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, id, "ASSOCIATION", "Carla");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        repository.update(id, null, null, null, null, null, null, false, true, T1);
        assertThat(repository.find(id).orElseThrow().geolocationConsentAt()).isEqualTo(T1);

        repository.update(id, null, null, null, null, null, null, false, true, T2);
        assertThat(repository.find(id).orElseThrow().geolocationConsentAt()).as("date du premier consentement").isEqualTo(T1);

        repository.update(id, "Carla C", null, null, null, null, null, false, null, T2);
        assertThat(repository.find(id).orElseThrow().geolocationConsent()).as("null = inchangé").isTrue();

        repository.update(id, null, null, null, null, null, null, false, false, T2);
        var withdrawn = repository.find(id).orElseThrow();
        assertThat(withdrawn.geolocationConsent()).isFalse();
        assertThat(withdrawn.geolocationConsentAt()).isNull();
    }

    @Test
    void the_photo_can_be_set_kept_and_removed() {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, id, "DONOR", "Dina");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        String key = "photos/" + id + "/" + UUID.randomUUID() + ".jpg";

        repository.update(id, null, null, null, null, null, key, false, null, T1);
        assertThat(repository.find(id).orElseThrow().photoUrl()).isEqualTo("/api/" + key);

        repository.update(id, "Dina D", null, null, null, null, null, false, null, T1);
        assertThat(repository.find(id).orElseThrow().photoUrl()).as("absent = inchangé").isEqualTo("/api/" + key);

        repository.update(id, null, null, null, null, null, null, true, null, T1);
        assertThat(repository.find(id).orElseThrow().photoUrl()).isNull();
    }
}
