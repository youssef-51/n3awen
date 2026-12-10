package ma.n3awen.core.gamification.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import ma.n3awen.core.gamification.dto.LeaderboardEntry;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Classement du mois sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon). */
@Testcontainers(disabledWithoutDocker = true)
class LeaderboardRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static LeaderboardRepository repository;

    private static final OffsetDateTime DEC = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime JAN = OffsetDateTime.of(2027, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime NOV = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();
    private static final UUID CARLA = UUID.randomUUID();
    private static final UUID DAVID = UUID.randomUUID();
    private static final UUID ASSO = UUID.randomUUID();
    private static final UUID SUSPENDED = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID PENALIZED = UUID.randomUUID();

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
        repository = new LeaderboardRepository(JdbcClient.create(dataSource));
        seed();
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    /**
     * Décembre : Alice (Guéliz) 50 + 30 = 80, Bob (Médina) 80 (ex æquo avec Alice), Carla (Guéliz) 40,
     * David (guéliz en minuscules) 10, Asso (Guéliz) 25 ; Penalized : 30 - 20 - 20 = -10 (absent).
     * Novembre : Alice 500. Janvier : Bob 999 (hors mois). Suspendu et admin : des points mais exclus.
     */
    private static void seed() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            user(c, ALICE, "DONOR", "ACTIVE", "Alice", "Guéliz");
            user(c, BOB, "DONOR", "ACTIVE", "Bob", "Médina");
            user(c, CARLA, "DONOR", "ACTIVE", "Carla", "Guéliz");
            user(c, DAVID, "DONOR", "ACTIVE", "David", "guéliz");
            user(c, ASSO, "ASSOCIATION", "ACTIVE", "Asso", "Guéliz");
            user(c, SUSPENDED, "DONOR", "SUSPENDED", "Suspendu", "Guéliz");
            user(c, ADMIN, "ADMIN", "ACTIVE", "Admin", "Guéliz");
            user(c, PENALIZED, "DONOR", "ACTIVE", "Pénalisé", "Guéliz");

            points(c, ALICE, 50, "2026-12-01T00:00:00Z");   // première seconde du mois : comptée
            points(c, ALICE, 30, "2026-12-20T12:00:00Z");
            points(c, ALICE, 500, "2026-11-30T23:59:59Z");  // dernier instant de novembre
            points(c, BOB, 80, "2026-12-10T08:00:00Z");
            points(c, BOB, 999, "2027-01-01T00:00:00Z");    // premier instant de janvier : exclu de décembre
            points(c, CARLA, 40, "2026-12-11T08:00:00Z");
            points(c, DAVID, 10, "2026-12-12T08:00:00Z");
            points(c, ASSO, 25, "2026-12-13T08:00:00Z");
            points(c, SUSPENDED, 300, "2026-12-14T08:00:00Z");
            points(c, ADMIN, 300, "2026-12-14T08:00:00Z");
            points(c, PENALIZED, 30, "2026-12-02T08:00:00Z");
            points(c, PENALIZED, -20, "2026-12-03T08:00:00Z", "PENALTY");
            points(c, PENALIZED, -20, "2026-12-04T08:00:00Z", "PENALTY");
        }
    }

    private static void user(Connection c, UUID id, String type, String status, String name, String quartier)
            throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, quartier, location)
                VALUES (?, ?, ?, ?, ?, TRUE, 'x', ?,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, status);
            ps.setString(4, name);
            ps.setString(5, id + "@test.ma");
            ps.setString(6, quartier);
            ps.executeUpdate();
        }
    }

    private static void points(Connection c, UUID user, int points, String at) throws Exception {
        points(c, user, points, at, "COLLECTED_DONOR");
    }

    private static void points(Connection c, UUID user, int points, String at, String reason) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO point_history (id, user_id, points, reason, created_at) VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, user);
            ps.setInt(3, points);
            ps.setString(4, reason);
            ps.setObject(5, OffsetDateTime.parse(at));
            ps.executeUpdate();
        }
    }

    private static java.util.List<String> names(java.util.List<LeaderboardEntry> entries) {
        return entries.stream().map(LeaderboardEntry::name).toList();
    }

    @Test
    void the_global_ranking_adds_up_only_the_points_of_the_requested_month() {
        var rows = repository.topAndMe(DEC, JAN, null, 10, UUID.randomUUID());

        // Alice et Bob : 80 chacun, rang 1 ; puis Carla 40, Asso 25, David 10
        assertThat(rows).extracting(LeaderboardEntry::rank).containsExactly(1, 1, 3, 4, 5);
        assertThat(names(rows)).containsExactly("Alice", "Bob", "Carla", "Asso", "David");
        assertThat(rows.get(0).points()).isEqualTo(80);
    }

    @Test
    void the_ranking_restarts_from_zero_each_month() {
        var november = repository.topAndMe(NOV, DEC, null, 10, UUID.randomUUID());
        var january = repository.topAndMe(JAN, JAN.plusMonths(1), null, 10, UUID.randomUUID());

        assertThat(names(november)).containsExactly("Alice");
        assertThat(november.get(0).points()).isEqualTo(500);
        assertThat(names(january)).containsExactly("Bob");
        assertThat(repository.topAndMe(JAN.plusMonths(1), JAN.plusMonths(2), null, 10, UUID.randomUUID())).isEmpty();
    }

    @Test
    void a_quartier_ranking_only_lists_its_own_accounts_ignoring_case() {
        var rows = repository.topAndMe(DEC, JAN, "Guéliz", 10, UUID.randomUUID());

        assertThat(names(rows)).containsExactly("Alice", "Carla", "Asso", "David"); // Bob (Médina) absent, David compté
        assertThat(rows.get(0).rank()).isEqualTo(1);
        assertThat(repository.topAndMe(DEC, JAN, "Médina", 10, UUID.randomUUID())).extracting(LeaderboardEntry::name)
                .containsExactly("Bob");
        assertThat(repository.topAndMe(DEC, JAN, "Massira", 10, UUID.randomUUID())).isEmpty();
    }

    @Test
    void suspended_accounts_admins_and_negative_totals_are_left_out() {
        var rows = repository.topAndMe(DEC, JAN, null, 100, UUID.randomUUID());

        assertThat(names(rows)).doesNotContain("Suspendu", "Admin", "Pénalisé");
    }

    @Test
    void the_limit_cuts_the_list_but_the_caller_is_always_returned_with_his_real_rank() {
        var rows = repository.topAndMe(DEC, JAN, null, 2, DAVID);

        assertThat(names(rows)).containsExactly("Alice", "Bob", "David");
        var me = rows.get(2);
        assertThat(me.me()).isTrue();
        assertThat(me.rank()).isEqualTo(5);
        assertThat(rows.stream().filter(LeaderboardEntry::me)).hasSize(1);
    }

    @Test
    void the_caller_is_flagged_inside_the_top_and_not_duplicated() {
        var rows = repository.topAndMe(DEC, JAN, null, 10, CARLA);

        assertThat(rows).hasSize(5);
        assertThat(rows.stream().filter(LeaderboardEntry::me).map(LeaderboardEntry::name)).containsExactly("Carla");
    }

    @Test
    void only_public_fields_are_exposed() {
        var alice = repository.topAndMe(DEC, JAN, null, 10, UUID.randomUUID()).get(0);

        assertThat(alice.quartier()).isEqualTo("Guéliz");
        assertThat(alice.type()).isEqualTo("DONOR");
    }
}
