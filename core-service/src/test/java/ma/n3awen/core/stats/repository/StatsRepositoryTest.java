package ma.n3awen.core.stats.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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

/** Statistiques sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : somme, périodes, taux, classement. */
@Testcontainers(disabledWithoutDocker = true)
class StatsRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static StatsRepository repository;

    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();
    private static final UUID ASSO_1 = UUID.randomUUID();
    private static final UUID ASSO_2 = UUID.randomUUID();

    private static final Instant NOV = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant DEC = Instant.parse("2026-12-01T00:00:00Z");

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
        repository = new StatsRepository(JdbcClient.create(dataSource));
        seed();
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    /**
     * Alice (donateur) : d1 5 kg collecté le 10/11 (30 min après la réservation), d2 3 kg collecté le 12/11 (10 min).
     * Bob (donateur) : d3 2 kg libéré faute de collecte, d4 1 kg réservé en cours, d5 4 kg collecté le 31/10 à 23h30.
     * Asso 1 : d1, d3 (libéré), d4 (actif), d5. Asso 2 : d2.
     */
    private static void seed() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            user(c, ALICE, "DONOR", "Alice");
            user(c, BOB, "DONOR", "Bob");
            user(c, ASSO_1, "ASSOCIATION", "Asso 1");
            user(c, ASSO_2, "ASSOCIATION", "Asso 2");

            UUID d1 = donation(c, ALICE, 5, "COLLECTED", "2026-11-10T09:00:00Z");
            UUID d2 = donation(c, ALICE, 3, "COLLECTED", "2026-11-12T08:00:00Z");
            UUID d3 = donation(c, BOB, 2, "AVAILABLE", "2026-11-12T10:00:00Z");
            UUID d4 = donation(c, BOB, 1, "RESERVED", "2026-11-12T12:00:00Z");
            UUID d5 = donation(c, BOB, 4, "COLLECTED", "2026-10-31T22:00:00Z");

            reservation(c, d1, ASSO_1, "COLLECTED", "2026-11-10T10:00:00Z", "2026-11-10T10:30:00Z");
            reservation(c, d2, ASSO_2, "COLLECTED", "2026-11-12T09:00:00Z", "2026-11-12T09:10:00Z");
            reservation(c, d3, ASSO_1, "RELEASED", "2026-11-12T11:00:00Z", null);
            reservation(c, d4, ASSO_1, "ACTIVE", "2026-11-12T13:00:00Z", null);
            reservation(c, d5, ASSO_1, "COLLECTED", "2026-10-31T23:00:00Z", "2026-10-31T23:30:00Z");

            exec(c, "INSERT INTO association_profiles (user_id, legal_name, registration_number, verification_status) "
                    + "VALUES ('" + ASSO_1 + "', 'Asso 1', 'RC-1', 'PENDING'), ('" + ASSO_2 + "', 'Asso 2', 'RC-2', 'APPROVED')");
            exec(c, "INSERT INTO reports (id, donation_id, reporter_id, reason) VALUES ('" + UUID.randomUUID() + "', '"
                    + d1 + "', '" + ASSO_1 + "', 'AUTRE')");
            exec(c, "UPDATE users SET points = 30, quartier = 'Guéliz' WHERE id = '" + ALICE + "'");
            exec(c, "INSERT INTO user_badges (user_id, badge_code) VALUES ('" + ALICE + "', 'HERO')");
        }
    }

    private static void exec(Connection c, String sql) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    private static void user(Connection c, UUID id, String type, String name) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, name);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
    }

    private static UUID donation(Connection c, UUID donor, int kg, String status, String createdAt) throws Exception {
        UUID id = UUID.randomUUID();
        Instant created = Instant.parse(createdAt);
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                VALUES (?, ?, 'Don', 'PLAT', 10, ?, CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326)
                        AS public.geography), ?, ?, ?)
                """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setInt(3, kg);
            ps.setObject(4, created.plusSeconds(86_400).atOffset(ZoneOffset.UTC));
            ps.setString(5, status);
            ps.setObject(6, created.atOffset(ZoneOffset.UTC));
            ps.executeUpdate();
        }
        return id;
    }

    private static void reservation(Connection c, UUID donation, UUID association, String status, String reservedAt,
                                    String collectedAt) throws Exception {
        Instant reserved = Instant.parse(reservedAt);
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status, pickup_code_hash,
                                          reserved_at, expires_at, collected_at)
                VALUES (?, ?, ?, ?, ?, 'x', ?, ?, ?)
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, donation);
            ps.setObject(3, association);
            ps.setObject(4, UUID.randomUUID());
            ps.setString(5, status);
            ps.setObject(6, reserved.atOffset(ZoneOffset.UTC));
            ps.setObject(7, reserved.plusSeconds(900).atOffset(ZoneOffset.UTC));
            ps.setObject(8, collectedAt == null ? null : Instant.parse(collectedAt).atOffset(ZoneOffset.UTC));
            ps.executeUpdate();
        }
    }

    @Test
    void a_donor_total_counts_only_collected_donations() {
        var alice = repository.collectedTotals(ALICE, true);
        var bob = repository.collectedTotals(BOB, true);

        assertThat(alice.kg()).isEqualByComparingTo("8");
        assertThat(alice.count()).isEqualTo(2);
        assertThat(bob.kg()).as("d3 libéré et d4 en cours ne comptent pas").isEqualByComparingTo("4");
        assertThat(bob.count()).isEqualTo(1);
    }

    @Test
    void an_association_total_counts_what_it_collected() {
        var asso1 = repository.collectedTotals(ASSO_1, false);

        assertThat(asso1.kg()).isEqualByComparingTo("9");
        assertThat(asso1.count()).isEqualTo(2);
        assertThat(repository.collectedTotals(ASSO_2, false).kg()).isEqualByComparingTo("3");
    }

    @Test
    void monthly_kg_groups_by_collection_month_in_utc() {
        var alice = repository.monthlyKg(ALICE, true, Instant.parse("2026-10-01T00:00:00Z"));
        var bob = repository.monthlyKg(BOB, true, Instant.parse("2026-10-01T00:00:00Z"));

        assertThat(alice).containsOnlyKeys("2026-11");
        assertThat(alice.get("2026-11")).isEqualByComparingTo("8");
        assertThat(bob).containsOnlyKeys("2026-10");
        assertThat(repository.monthlyKg(BOB, true, NOV)).as("avant 'since' : exclu").isEmpty();
    }

    @Test
    void the_period_total_excludes_collections_outside_the_dates() {
        var november = repository.collectedBetween(NOV, DEC);

        assertThat(november.kg()).isEqualByComparingTo("8");
        assertThat(november.count()).isEqualTo(2);
        assertThat(repository.collectedBetween(Instant.EPOCH, DEC).kg()).isEqualByComparingTo("12");
    }

    @Test
    void the_collection_rate_inputs_ignore_reservations_still_in_progress() {
        var outcomes = repository.reservationOutcomes(NOV, DEC);

        assertThat(outcomes.collected()).isEqualTo(2);
        assertThat(outcomes.released()).isEqualTo(1);
    }

    @Test
    void the_average_time_to_collect_is_in_minutes() {
        assertThat(repository.averageMinutesToCollect(NOV, DEC)).isEqualTo(20.0);
        assertThat(repository.averageMinutesToCollect(Instant.parse("2027-01-01T00:00:00Z"),
                Instant.parse("2027-02-01T00:00:00Z"))).isNull();
    }

    @Test
    void per_day_series_count_donations_created_and_kg_collected() {
        var created = repository.donationsPerDay(NOV, DEC);
        var kg = repository.collectedKgPerDay(NOV, DEC);

        assertThat(created).containsEntry(LocalDate.parse("2026-11-10"), 1).containsEntry(LocalDate.parse("2026-11-12"), 3);
        assertThat(kg.get(LocalDate.parse("2026-11-10"))).isEqualByComparingTo("5");
        assertThat(kg.get(LocalDate.parse("2026-11-12"))).isEqualByComparingTo("3");
        assertThat(kg).hasSize(2);
    }

    @Test
    void top_donors_are_ranked_by_kg_collected_in_the_period() {
        var top = repository.topDonors(NOV, DEC, 5);

        assertThat(top).hasSize(1);
        assertThat(top.get(0).name()).isEqualTo("Alice");
        assertThat(top.get(0).kg()).isEqualByComparingTo("8");
        assertThat(top.get(0).donationsCount()).isEqualTo(2);
        assertThat(repository.topDonors(Instant.EPOCH, DEC, 1)).as("limite").hasSize(1);
        assertThat(repository.topDonors(Instant.EPOCH, DEC, 5)).extracting("name").containsExactly("Alice", "Bob");
    }

    @Test
    void donations_are_counted_per_quartier_of_the_donor_with_a_null_quartier_kept_apart() {
        var rows = repository.donationsPerQuartier(NOV, DEC);

        // Alice (Guéliz) : d1 et d2 en novembre ; Bob (sans quartier) : d3 et d4 en novembre, d5 est d'octobre
        assertThat(rows).extracting("quartier", "donations")
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("Guéliz", 2),
                        org.assertj.core.groups.Tuple.tuple(null, 2));
        assertThat(repository.donationsPerQuartier(Instant.parse("2027-01-01T00:00:00Z"),
                Instant.parse("2027-02-01T00:00:00Z"))).isEmpty();
    }

    @Test
    void collected_kg_per_quartier_only_counts_collections_made_in_the_period() {
        var rows = repository.collectedKgPerQuartier(NOV, DEC);

        // Novembre : seul Alice (Guéliz) a été collectée (5 + 3 kg) ; la collecte de Bob date du 31 octobre
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).quartier()).isEqualTo("Guéliz");
        assertThat(rows.get(0).kg()).isEqualByComparingTo("8");
        var all = repository.collectedKgPerQuartier(Instant.EPOCH, DEC);
        assertThat(all).hasSize(2); // Guéliz 8 kg et sans quartier 4 kg
    }

    @Test
    void active_users_counts_donors_and_associations_once_each() {
        assertThat(repository.activeUsersBetween(NOV, DEC)).isEqualTo(4);
        assertThat(repository.donationsCreatedBetween(NOV, DEC)).isEqualTo(4);
    }

    @Test
    void admin_counters_and_personal_extras() {
        assertThat(repository.pendingAssociations()).isEqualTo(1);
        assertThat(repository.openReports()).isEqualTo(1);
        assertThat(repository.points(ALICE)).isEqualTo(30);
        assertThat(repository.points(UUID.randomUUID())).isZero();
        assertThat(repository.badges(ALICE)).containsExactly("HERO");
        assertThat(repository.badges(BOB)).isEmpty();
    }


    /**
     * Dons en 2030 (hors de toutes les périodes des autres tests) : seuls ceux visibles des associations, d'un compte
     * actif, remontent, du plus récent au plus ancien, dans la limite demandée.
     */
    @Test
    void latest_public_donations_skip_hidden_cancelled_expired_and_inactive_donors() throws Exception {
        UUID banned = UUID.randomUUID();
        try (Connection c = dataSource.getConnection()) {
            user(c, banned, "DONOR", "Banni");
            exec(c, "UPDATE users SET status = 'BANNED' WHERE id = '" + banned + "'");
            titled(c, donation(c, ALICE, 1, "AVAILABLE", "2030-01-01T10:00:00Z"), "Plus ancien");
            titled(c, donation(c, ALICE, 1, "COLLECTED", "2030-01-02T10:00:00Z"), "Collecté");
            titled(c, donation(c, BOB, 1, "RESERVED", "2030-01-03T10:00:00Z"), "Réservé");
            titled(c, donation(c, ALICE, 1, "HIDDEN", "2030-01-04T10:00:00Z"), "Masqué");
            titled(c, donation(c, ALICE, 1, "CANCELLED", "2030-01-05T10:00:00Z"), "Annulé");
            titled(c, donation(c, ALICE, 1, "EXPIRED", "2030-01-06T10:00:00Z"), "Expiré");
            titled(c, donation(c, banned, 1, "AVAILABLE", "2030-01-07T10:00:00Z"), "Compte banni");
        }

        var latest = repository.latestPublicDonations(3);

        assertThat(latest).extracting(StatsRepository.LatestDonation::title)
                .containsExactly("Réservé", "Collecté", "Plus ancien");
        assertThat(latest.getFirst().type()).isEqualTo("PLAT");
        assertThat(latest.getLast().quartier()).isEqualTo("Guéliz");
        assertThat(repository.latestPublicDonations(1)).hasSize(1);
    }

    private static void titled(Connection c, UUID donation, String title) throws Exception {
        exec(c, "UPDATE donations SET title = '" + title + "' WHERE id = '" + donation + "'");
    }
}
