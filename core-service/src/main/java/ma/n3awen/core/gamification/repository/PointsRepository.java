package ma.n3awen.core.gamification.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.dto.BadgeAward;
import ma.n3awen.core.gamification.model.PointReason;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** point_history et compteurs de users (points, total_kg). */
@Repository
@RequiredArgsConstructor
public class PointsRepository {

    private final JdbcClient jdbc;

    /**
     * Ajoute une ligne d'historique et met à jour les compteurs de l'utilisateur dans le même appel.
     * {@code kg} s'ajoute à users.total_kg (0 pour une pénalité). Doit s'exécuter dans la transaction de l'appelant.
     */
    public void credit(UUID userId, int points, PointReason reason, UUID donationId, BigDecimal kg,
            OffsetDateTime now) {
        jdbc.sql("""
                INSERT INTO point_history (id, user_id, points, reason, donation_id, created_at)
                VALUES (:id, :user, :points, :reason, :donation, :now)
                """)
                .param("id", UUID.randomUUID())
                .param("user", userId)
                .param("points", points)
                .param("reason", reason.name())
                .param("donation", donationId)
                .param("now", now)
                .update();
        int updated = jdbc.sql("""
                UPDATE users SET points = points + :points, total_kg = total_kg + :kg WHERE id = :user
                """)
                .param("points", points)
                .param("kg", kg)
                .param("user", userId)
                .update();
        if (updated != 1) {
            throw new IllegalStateException("Utilisateur " + userId + " introuvable : points non crédités");
        }
    }

    /**
     * Attribue d'un coup tous les badges dont le seuil de kilos est atteint (users.total_kg) et que l'utilisateur
     * n'a pas encore. À appeler après {@link #credit} : le total est déjà à jour dans la même transaction. Un badge
     * déjà obtenu garde sa date (ON CONFLICT DO NOTHING), et deux collectes simultanées ne l'attribuent qu'une fois.
     *
     * @return les badges gagnés à cet appel, du plus petit seuil au plus grand (liste vide si rien de nouveau)
     */
    public List<BadgeAward> awardBadges(UUID userId, OffsetDateTime now) {
        return jdbc.sql("""
                WITH earned AS (
                    INSERT INTO user_badges (user_id, badge_code, earned_at)
                    SELECT u.id, b.code, :now
                    FROM users u JOIN badges b ON b.threshold_kg <= u.total_kg
                    WHERE u.id = :user
                    ON CONFLICT (user_id, badge_code) DO NOTHING
                    RETURNING badge_code
                )
                SELECT b.code, b.name, b.threshold_kg
                FROM earned e JOIN badges b ON b.code = e.badge_code
                ORDER BY b.threshold_kg
                """)
                .param("user", userId)
                .param("now", now)
                .query((rs, i) -> new BadgeAward(rs.getString("code"), rs.getString("name"),
                        rs.getInt("threshold_kg")))
                .list();
    }

    /** Date de la dernière pénalité (PENALTY) non annulée de l'utilisateur, vide s'il n'en a pas. */
    public Optional<Instant> lastPenaltyAt(UUID userId) {
        return jdbc.sql("""
                SELECT created_at FROM point_history
                WHERE user_id = :user AND reason = 'PENALTY' AND NOT EXISTS (
                    SELECT 1 FROM point_history c WHERE c.cancels_id = point_history.id)
                ORDER BY created_at DESC LIMIT 1
                """)
                .param("user", userId)
                .query((rs, i) -> rs.getObject("created_at", OffsetDateTime.class).toInstant())
                .optional();
    }

    /** Nombre de pénalités non annulées depuis {@code since} (chaque pénalité accompagne un blocage). */
    public int countPenaltiesSince(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM point_history
                WHERE user_id = :user AND reason = 'PENALTY' AND created_at >= :since AND NOT EXISTS (
                    SELECT 1 FROM point_history c WHERE c.cancels_id = point_history.id)
                """)
                .param("user", userId)
                .param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC))
                .query((rs, i) -> rs.getInt(1))
                .single();
    }

    /** Pénalité encore valable : sa ligne, ses points (négatifs), sa date, et si une plus récente existe après elle. */
    public record Penalty(UUID id, int points, boolean latest) {
    }

    /**
     * Première pénalité non annulée de l'utilisateur pour ce don depuis {@code since} (celle de la non-collecte
     * qu'on conteste : elle date d'après l'échéance de la réservation).
     */
    public Optional<Penalty> findCancellablePenalty(UUID userId, UUID donationId, Instant since) {
        return jdbc.sql("""
                SELECT p.id, p.points,
                       NOT EXISTS (SELECT 1 FROM point_history n
                                   WHERE n.user_id = p.user_id AND n.reason = 'PENALTY' AND n.created_at > p.created_at
                                     AND NOT EXISTS (SELECT 1 FROM point_history c WHERE c.cancels_id = n.id)) AS latest
                FROM point_history p
                WHERE p.user_id = :user AND p.donation_id = :donation AND p.reason = 'PENALTY'
                  AND p.created_at >= :since
                  AND NOT EXISTS (SELECT 1 FROM point_history c WHERE c.cancels_id = p.id)
                ORDER BY p.created_at
                LIMIT 1
                """)
                .param("user", userId)
                .param("donation", donationId)
                .param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC))
                .query((rs, i) -> new Penalty(rs.getObject("id", UUID.class), rs.getInt("points"),
                        rs.getBoolean("latest")))
                .optional();
    }

    /**
     * Annule la pénalité : ligne PENALTY_CANCELLED de +points qui pointe vers elle, compteur mis à jour.
     * La ligne d'origine n'est jamais supprimée ni modifiée.
     */
    public void cancelPenalty(UUID userId, Penalty penalty, UUID donationId, OffsetDateTime now) {
        int restored = -penalty.points();
        jdbc.sql("""
                INSERT INTO point_history (id, user_id, points, reason, donation_id, created_at, cancels_id)
                VALUES (:id, :user, :points, 'PENALTY_CANCELLED', :donation, :now, :cancels)
                """)
                .param("id", UUID.randomUUID())
                .param("user", userId)
                .param("points", restored)
                .param("donation", donationId)
                .param("now", now)
                .param("cancels", penalty.id())
                .update();
        jdbc.sql("UPDATE users SET points = points + :points WHERE id = :user")
                .param("points", restored)
                .param("user", userId)
                .update();
    }
}
