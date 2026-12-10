package ma.n3awen.core.gamification.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import ma.n3awen.core.gamification.model.PointReason;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Points sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : historique, compteurs et garde-fou. */
@Testcontainers(disabledWithoutDocker = true)
class PointsRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;
    private static PointsRepository repository;

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 6, 10, 0, 0, 0, ZoneOffset.UTC);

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
        jdbc = JdbcClient.create(dataSource);
        repository = new PointsRepository(jdbc);
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertUser(String type) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, "Compte " + type);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    /** created_at 5 h avant l'échéance pour respecter chk_donation_expire. */
    private static UUID insertDonation(UUID donor) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, 'Don', 'PLAT', 10, 5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + interval '2 hours', 'COLLECTED', now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.executeUpdate();
        }
        return id;
    }

    private static int points(UUID user) {
        return jdbc.sql("SELECT points FROM users WHERE id = ?").param(user).query((rs, i) -> rs.getInt(1)).single();
    }

    private static BigDecimal totalKg(UUID user) {
        return jdbc.sql("SELECT total_kg FROM users WHERE id = ?").param(user)
                .query((rs, i) -> rs.getBigDecimal(1)).single();
    }

    private static int history(UUID user, PointReason reason) {
        return jdbc.sql("SELECT count(*) FROM point_history WHERE user_id = ? AND reason = ?")
                .param(user).param(reason.name()).query((rs, i) -> rs.getInt(1)).single();
    }

    @Test
    void a_credit_adds_a_history_line_and_updates_points_and_kilos() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID donation = insertDonation(donor);

        repository.credit(donor, 50, PointReason.COLLECTED_DONOR, donation, new BigDecimal("5"), NOW);

        assertThat(points(donor)).isEqualTo(50);
        assertThat(totalKg(donor)).isEqualByComparingTo("5");
        var line = jdbc.sql("SELECT points, reason, donation_id, created_at FROM point_history WHERE user_id = ?")
                .param(donor).query((rs, i) -> new Object[] {rs.getInt(1), rs.getString(2),
                        rs.getObject(3, UUID.class), rs.getObject(4, OffsetDateTime.class)}).single();
        assertThat(line[0]).isEqualTo(50);
        assertThat(line[1]).isEqualTo("COLLECTED_DONOR");
        assertThat(line[2]).isEqualTo(donation);
        assertThat(((OffsetDateTime) line[3]).toInstant()).isEqualTo(NOW.toInstant());
    }

    @Test
    void credits_add_up_over_several_collections() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donor = insertUser("DONOR");

        repository.credit(association, 25, PointReason.COLLECTED_ASSOCIATION, insertDonation(donor),
                new BigDecimal("5"), NOW);
        repository.credit(association, 63, PointReason.COLLECTED_ASSOCIATION, insertDonation(donor),
                new BigDecimal("12.5"), NOW);

        assertThat(points(association)).isEqualTo(88);
        assertThat(totalKg(association)).isEqualByComparingTo("17.5");
        assertThat(history(association, PointReason.COLLECTED_ASSOCIATION)).isEqualTo(2);
    }

    @Test
    void the_same_collection_cannot_credit_the_same_person_twice() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID donation = insertDonation(donor);
        repository.credit(donor, 50, PointReason.COLLECTED_DONOR, donation, new BigDecimal("5"), NOW);

        assertThatThrownBy(() -> repository.credit(donor, 50, PointReason.COLLECTED_DONOR, donation,
                new BigDecimal("5"), NOW)).isInstanceOf(DuplicateKeyException.class);

        assertThat(points(donor)).isEqualTo(50); // l'insertion refusée n'a rien modifié
    }

    @Test
    void the_same_donation_credits_the_donor_and_the_association_separately() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(donor);

        repository.credit(donor, 50, PointReason.COLLECTED_DONOR, donation, new BigDecimal("5"), NOW);
        repository.credit(association, 25, PointReason.COLLECTED_ASSOCIATION, donation, new BigDecimal("5"), NOW);

        assertThat(points(donor)).isEqualTo(50);
        assertThat(points(association)).isEqualTo(25);
    }

    @Test
    void penalties_are_not_limited_to_one_per_donation() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(insertUser("DONOR"));

        repository.credit(association, -10, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW);
        repository.credit(association, -10, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW);

        assertThat(history(association, PointReason.PENALTY)).isEqualTo(2);
        assertThat(points(association)).isEqualTo(-20);
    }

    @Test
    void an_unknown_user_is_refused() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"));

        assertThatThrownBy(() -> repository.credit(UUID.randomUUID(), 10, PointReason.COLLECTED_DONOR, donation,
                BigDecimal.ONE, NOW)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void a_penalty_line_lowers_the_points_and_is_found_as_the_last_penalty() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(insertUser("DONOR"));
        assertThat(repository.lastPenaltyAt(association)).isEmpty();

        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(5));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW);

        assertThat(points(association)).isEqualTo(-40); // le total peut devenir négatif
        assertThat(totalKg(association)).isEqualByComparingTo("0");
        assertThat(repository.lastPenaltyAt(association)).contains(NOW.toInstant());
    }

    @Test
    void only_penalties_inside_the_window_are_counted() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donor = insertUser("DONOR");
        UUID donation = insertDonation(donor);
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(100));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(60));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW);
        repository.credit(association, 25, PointReason.COLLECTED_ASSOCIATION, donation, new BigDecimal("5"), NOW);

        assertThat(repository.countPenaltiesSince(association, NOW.minusDays(90).toInstant())).isEqualTo(2);
        assertThat(repository.countPenaltiesSince(association, NOW.minusDays(10).toInstant())).isEqualTo(1);
        assertThat(repository.countPenaltiesSince(insertUser("ASSOCIATION"), NOW.minusDays(90).toInstant())).isZero();
    }

    @Test
    void a_cancelled_penalty_is_kept_but_no_longer_counts() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(insertUser("DONOR"));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(10));

        var penalty = repository.findCancellablePenalty(association, donation, NOW.minusDays(11).toInstant())
                .orElseThrow();
        assertThat(penalty.points()).isEqualTo(-20);
        assertThat(penalty.latest()).isTrue();

        repository.cancelPenalty(association, penalty, donation, NOW);

        assertThat(points(association)).isZero(); // -20 puis +20
        assertThat(history(association, PointReason.PENALTY)).isEqualTo(1); // la ligne d'origine reste
        assertThat(history(association, PointReason.PENALTY_CANCELLED)).isEqualTo(1);
        assertThat(repository.lastPenaltyAt(association)).isEmpty();
        assertThat(repository.countPenaltiesSince(association, NOW.minusDays(90).toInstant())).isZero();
        assertThat(repository.findCancellablePenalty(association, donation, NOW.minusDays(11).toInstant())).isEmpty();
    }

    @Test
    void a_penalty_cannot_be_cancelled_twice() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donation = insertDonation(insertUser("DONOR"));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(1));
        var penalty = repository.findCancellablePenalty(association, donation, NOW.minusDays(2).toInstant())
                .orElseThrow();
        repository.cancelPenalty(association, penalty, donation, NOW);

        assertThatThrownBy(() -> repository.cancelPenalty(association, penalty, donation, NOW))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void only_the_penalty_of_this_donation_after_the_deadline_is_found() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donor = insertUser("DONOR");
        UUID donation = insertDonation(donor);
        UUID other = insertDonation(donor);
        repository.credit(association, -20, PointReason.PENALTY, other, BigDecimal.ZERO, NOW.minusDays(1));
        repository.credit(association, -20, PointReason.PENALTY, donation, BigDecimal.ZERO, NOW.minusDays(20));

        assertThat(repository.findCancellablePenalty(association, donation, NOW.minusDays(2).toInstant())).isEmpty();
        assertThat(repository.findCancellablePenalty(association, UUID.randomUUID(), NOW.minusDays(30).toInstant()))
                .isEmpty();
    }

    @Test
    void an_older_penalty_is_not_the_latest_once_a_newer_one_exists() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        UUID donor = insertUser("DONOR");
        UUID first = insertDonation(donor);
        UUID second = insertDonation(donor);
        repository.credit(association, -20, PointReason.PENALTY, first, BigDecimal.ZERO, NOW.minusDays(10));
        repository.credit(association, -20, PointReason.PENALTY, second, BigDecimal.ZERO, NOW.minusDays(2));

        assertThat(repository.findCancellablePenalty(association, first, NOW.minusDays(11).toInstant())
                .orElseThrow().latest()).isFalse();
        assertThat(repository.findCancellablePenalty(association, second, NOW.minusDays(3).toInstant())
                .orElseThrow().latest()).isTrue();
    }

    private static java.util.List<String> codes(java.util.List<ma.n3awen.core.gamification.dto.BadgeAward> awards) {
        return awards.stream().map(ma.n3awen.core.gamification.dto.BadgeAward::code).toList();
    }

    private static java.util.List<String> badges(UUID user) {
        return jdbc.sql("SELECT badge_code FROM user_badges WHERE user_id = ? ORDER BY badge_code")
                .param(user).query(String.class).list();
    }

    private static OffsetDateTime earnedAt(UUID user, String badge) {
        return jdbc.sql("SELECT earned_at FROM user_badges WHERE user_id = ? AND badge_code = ?")
                .param(user).param(badge).query((rs, i) -> rs.getObject(1, OffsetDateTime.class)).single();
    }

    private void collect(UUID user, String kg) throws Exception {
        UUID donor = insertUser("DONOR");
        repository.credit(user, 10, PointReason.COLLECTED_ASSOCIATION, insertDonation(donor), new BigDecimal(kg), NOW);
    }

    @Test
    void no_badge_below_100_kg_then_hero_at_exactly_100_kg() throws Exception {
        UUID association = insertUser("ASSOCIATION");

        collect(association, "99.9");
        assertThat(repository.awardBadges(association, NOW)).isEmpty();
        assertThat(badges(association)).isEmpty();

        collect(association, "0.1");
        assertThat(codes(repository.awardBadges(association, NOW))).containsExactly("HERO");
        assertThat(badges(association)).containsExactly("HERO");
    }

    @Test
    void each_threshold_unlocks_its_badge_once_and_keeps_the_earlier_date() throws Exception {
        UUID association = insertUser("ASSOCIATION");
        collect(association, "120");
        repository.awardBadges(association, NOW);
        OffsetDateTime heroDate = earnedAt(association, "HERO");

        collect(association, "400"); // 520 kg
        var later = NOW.plusDays(3);
        assertThat(codes(repository.awardBadges(association, later))).containsExactly("LEGEND");
        assertThat(repository.awardBadges(association, later)).isEmpty(); // rien de nouveau : idempotent

        collect(association, "500"); // 1 020 kg
        assertThat(codes(repository.awardBadges(association, later.plusDays(1)))).containsExactly("AMBASSADOR");

        assertThat(badges(association)).containsExactly("AMBASSADOR", "HERO", "LEGEND");
        assertThat(earnedAt(association, "HERO").toInstant()).isEqualTo(heroDate.toInstant()); // date d'origine gardée
        assertThat(earnedAt(association, "LEGEND").toInstant()).isEqualTo(later.toInstant());
    }

    @Test
    void a_big_collection_unlocks_several_badges_at_once() throws Exception {
        UUID donor = insertUser("DONOR");
        collect(donor, "1200");

        var awarded = repository.awardBadges(donor, NOW);
        assertThat(codes(awarded)).containsExactly("HERO", "LEGEND", "AMBASSADOR"); // du plus petit seuil au plus grand
        assertThat(awarded.get(0).name()).isEqualTo("Héros Anti-Gaspillage");
        assertThat(awarded.get(0).thresholdKg()).isEqualTo(100);
        assertThat(awarded.get(2).name()).isEqualTo("Ambassadeur N3awen");
    }

    @Test
    void awarding_badges_does_not_touch_other_users() throws Exception {
        UUID rich = insertUser("DONOR");
        UUID poor = insertUser("DONOR");
        collect(rich, "150");
        collect(poor, "10");

        repository.awardBadges(rich, NOW);

        assertThat(badges(rich)).containsExactly("HERO");
        assertThat(badges(poor)).isEmpty();
    }
}
