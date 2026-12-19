package ma.n3awen.core.stats.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.stats.dto.StatsDtos.TopDonor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Requêtes de statistiques (US-27), en lecture seule. Source de vérité : les réservations COLLECTED et le poids de
 * leur don. On ne lit pas users.total_kg, qui n'est alimenté qu'avec les points (N3W-34).
 * Les dates et mois sont en UTC.
 */
@Repository
@RequiredArgsConstructor
public class StatsRepository {

    /** Kilos et nombre de collectes ; du côté donateur ou du côté association. */
    public record Totals(BigDecimal kg, int count) {
    }

    /** Ligne brute d'un don récent : le quartier est celui du donateur, tel qu'il est enregistré. */
    public record LatestDonation(String title, String type, String quartier, Instant createdAt) {
    }

    private final JdbcClient jdbc;

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    // ---------------------------------------------------------------- statistiques personnelles

    public Totals collectedTotals(UUID userId, boolean donorSide) {
        return jdbc.sql("""
                SELECT COALESCE(sum(d.weight_kg), 0) AS kg, count(*) AS n
                FROM reservations r JOIN donations d ON d.id = r.donation_id
                WHERE r.status = 'COLLECTED' AND %s = :user
                """.formatted(donorSide ? "d.donor_id" : "r.association_id"))
                .param("user", userId)
                .query((rs, i) -> new Totals(rs.getBigDecimal("kg"), rs.getInt("n")))
                .single();
    }

    /** Kilos collectés par mois (AAAA-MM) depuis {@code since}, mois sans collecte absents. */
    public Map<String, BigDecimal> monthlyKg(UUID userId, boolean donorSide, Instant since) {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT to_char(r.collected_at AT TIME ZONE 'UTC', 'YYYY-MM') AS month, sum(d.weight_kg) AS kg
                FROM reservations r JOIN donations d ON d.id = r.donation_id
                WHERE r.status = 'COLLECTED' AND %s = :user AND r.collected_at >= :since
                GROUP BY 1 ORDER BY 1
                """.formatted(donorSide ? "d.donor_id" : "r.association_id"))
                .param("user", userId)
                .param("since", utc(since))
                .query((rs, i) -> result.put(rs.getString("month"), rs.getBigDecimal("kg")))
                .list();
        return result;
    }

    public int points(UUID userId) {
        return jdbc.sql("SELECT points FROM users WHERE id = :user").param("user", userId)
                .query(Integer.class).optional().orElse(0);
    }

    public List<String> badges(UUID userId) {
        return jdbc.sql("SELECT badge_code FROM user_badges WHERE user_id = :user ORDER BY earned_at")
                .param("user", userId).query(String.class).list();
    }

    // ---------------------------------------------------------------- plateforme

    public Totals collectedBetween(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT COALESCE(sum(d.weight_kg), 0) AS kg, count(*) AS n
                FROM reservations r JOIN donations d ON d.id = r.donation_id
                WHERE r.status = 'COLLECTED' AND r.collected_at >= :from AND r.collected_at < :to
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> new Totals(rs.getBigDecimal("kg"), rs.getInt("n"))).single();
    }

    public int donationsCreatedBetween(Instant from, Instant to) {
        return jdbc.sql("SELECT count(*) FROM donations WHERE created_at >= :from AND created_at < :to")
                .param("from", utc(from)).param("to", utc(to)).query(Integer.class).single();
    }

    public int activeUsersBetween(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT count(DISTINCT uid) FROM (
                    SELECT donor_id AS uid FROM donations WHERE created_at >= :from AND created_at < :to
                    UNION ALL
                    SELECT association_id FROM reservations WHERE reserved_at >= :from AND reserved_at < :to
                ) active
                """).param("from", utc(from)).param("to", utc(to)).query(Integer.class).single();
    }

    /** Réservations de la période terminées par une collecte ou par une libération faute de collecte. */
    public record Outcomes(int collected, int released) {
    }

    public Outcomes reservationOutcomes(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'COLLECTED') AS collected,
                       count(*) FILTER (WHERE status = 'RELEASED') AS released
                FROM reservations WHERE reserved_at >= :from AND reserved_at < :to
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> new Outcomes(rs.getInt("collected"), rs.getInt("released"))).single();
    }

    public Double averageMinutesToCollect(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT avg(extract(epoch FROM (collected_at - reserved_at)) / 60.0)
                FROM reservations
                WHERE status = 'COLLECTED' AND collected_at >= :from AND collected_at < :to
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> rs.getObject(1) == null ? null : rs.getDouble(1)).optional().orElse(null);
    }

    public Map<LocalDate, Integer> donationsPerDay(Instant from, Instant to) {
        Map<LocalDate, Integer> result = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n
                FROM donations WHERE created_at >= :from AND created_at < :to GROUP BY 1
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> result.put(rs.getObject("day", LocalDate.class), rs.getInt("n"))).list();
        return result;
    }

    public Map<LocalDate, BigDecimal> collectedKgPerDay(Instant from, Instant to) {
        Map<LocalDate, BigDecimal> result = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT CAST(r.collected_at AT TIME ZONE 'UTC' AS date) AS day, sum(d.weight_kg) AS kg
                FROM reservations r JOIN donations d ON d.id = r.donation_id
                WHERE r.status = 'COLLECTED' AND r.collected_at >= :from AND r.collected_at < :to GROUP BY 1
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> result.put(rs.getObject("day", LocalDate.class), rs.getBigDecimal("kg"))).list();
        return result;
    }

    /** Dons publiés dans la période, par quartier du donateur (null = sans quartier). */
    public record QuartierCount(String quartier, int donations) {
    }

    /** Kilos collectés dans la période, par quartier du donateur (null = sans quartier). */
    public record QuartierKg(String quartier, BigDecimal kg) {
    }

    public List<QuartierCount> donationsPerQuartier(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT u.quartier, count(*) AS n
                FROM donations d JOIN users u ON u.id = d.donor_id
                WHERE d.created_at >= :from AND d.created_at < :to
                GROUP BY u.quartier
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> new QuartierCount(rs.getString("quartier"), rs.getInt("n"))).list();
    }

    public List<QuartierKg> collectedKgPerQuartier(Instant from, Instant to) {
        return jdbc.sql("""
                SELECT u.quartier, sum(d.weight_kg) AS kg
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = d.donor_id
                WHERE r.status = 'COLLECTED' AND r.collected_at >= :from AND r.collected_at < :to
                GROUP BY u.quartier
                """).param("from", utc(from)).param("to", utc(to))
                .query((rs, i) -> new QuartierKg(rs.getString("quartier"), rs.getBigDecimal("kg"))).list();
    }

    public List<TopDonor> topDonors(Instant from, Instant to, int limit) {
        return jdbc.sql("""
                SELECT u.name, sum(d.weight_kg) AS kg, count(*) AS n
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = d.donor_id
                WHERE r.status = 'COLLECTED' AND r.collected_at >= :from AND r.collected_at < :to
                GROUP BY u.id, u.name ORDER BY kg DESC, u.name LIMIT :limit
                """).param("from", utc(from)).param("to", utc(to)).param("limit", limit)
                .query((rs, i) -> new TopDonor(rs.getString("name"), rs.getBigDecimal("kg"), rs.getInt("n"))).list();
    }

    public int pendingAssociations() {
        return jdbc.sql("SELECT count(*) FROM association_profiles WHERE verification_status = 'PENDING'")
                .query(Integer.class).single();
    }

    public int openReports() {
        return jdbc.sql("SELECT count(*) FROM reports WHERE status = 'OPEN'").query(Integer.class).single();
    }

    /**
     * Derniers dons publiés pour la page d'accueil : seulement ceux que les associations ont pu voir (disponibles,
     * réservés, collectés), jamais un don masqué, annulé ou expiré, ni celui d'un compte qui n'est plus actif.
     */
    public List<LatestDonation> latestPublicDonations(int limit) {
        return jdbc.sql("""
                SELECT d.title, d.type, u.quartier, d.created_at
                FROM donations d JOIN users u ON u.id = d.donor_id
                WHERE d.status IN ('AVAILABLE', 'RESERVED', 'COLLECTED') AND u.status = 'ACTIVE'
                ORDER BY d.created_at DESC, d.id
                LIMIT :limit
                """).param("limit", limit)
                .query((rs, i) -> new LatestDonation(rs.getString("title"), rs.getString("type"),
                        rs.getString("quartier"), rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
