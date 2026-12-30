package ma.n3awen.core.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
 * N3W-59 : les migrations du profil « demo » (db/demo) s'appliquent après le schéma réel, et les données de démo sont
 * cohérentes (catégories des donateurs, historique, compteurs, badges). Docker requis, ignoré sinon.
 */
@Testcontainers(disabledWithoutDocker = true)
class DemoDataMigrationTest {

    private static GenericContainer<?> postgres;
    private static JdbcClient jdbc;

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
        // Les mêmes emplacements que application-demo.yml
        Flyway.configure().dataSource(url, "test", "test")
                .schemas("core").defaultSchema("core").createSchemas(true)
                .locations("classpath:db/migration", "classpath:db/demo").load().migrate();

        jdbc = JdbcClient.create(new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test"));
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    @Test
    void every_demo_donor_says_who_they_are_and_nobody_else_does() {
        List<String> categories = jdbc.sql("SELECT donor_category FROM users WHERE type = 'DONOR' ORDER BY email")
                .query(String.class).list();
        // boulangerie@, hotel@, restaurant@
        assertThat(categories).containsExactly("BOULANGERIE", "HOTEL", "RESTAURANT");
        assertThat(jdbc.sql("SELECT count(*) FROM users WHERE type <> 'DONOR' AND donor_category IS NOT NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void the_history_is_made_of_collected_donations_each_with_a_collected_reservation() {
        assertThat(jdbc.sql("SELECT count(*) FROM donations WHERE status = 'COLLECTED'")
                .query(Integer.class).single()).isEqualTo(9);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM donations d JOIN reservations r ON r.donation_id = d.id
                WHERE d.status = 'COLLECTED' AND r.status = 'COLLECTED' AND r.collected_at IS NOT NULL
                """).query(Integer.class).single()).isEqualTo(9);
        // Les trois dons du jour de la démo restent disponibles
        assertThat(jdbc.sql("SELECT count(*) FROM donations WHERE status = 'AVAILABLE'")
                .query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void the_counters_of_each_account_match_their_point_history() {
        Integer mismatches = jdbc.sql("""
                SELECT count(*) FROM users u
                WHERE u.points <> COALESCE((SELECT sum(points) FROM point_history ph WHERE ph.user_id = u.id), 0)
                """).query(Integer.class).single();
        assertThat(mismatches).isZero();
    }

    @Test
    void the_bakery_has_the_hero_badge_and_the_pending_association_has_no_history() {
        assertThat(jdbc.sql("""
                SELECT badge_code FROM user_badges ub JOIN users u ON u.id = ub.user_id
                WHERE u.email = 'boulangerie@demo.ma'
                """).query(String.class).list()).containsExactly("HERO");
        assertThat(jdbc.sql("SELECT points FROM users WHERE email = 'nour@demo.ma'")
                .query(Integer.class).single()).isZero();
    }
}
