package ma.n3awen.core.gamification.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

    /** Date de la dernière pénalité (PENALTY) de l'utilisateur, vide s'il n'en a jamais eu. */
    public Optional<Instant> lastPenaltyAt(UUID userId) {
        return jdbc.sql("""
                SELECT created_at FROM point_history
                WHERE user_id = :user AND reason = 'PENALTY'
                ORDER BY created_at DESC LIMIT 1
                """)
                .param("user", userId)
                .query((rs, i) -> rs.getObject("created_at", OffsetDateTime.class).toInstant())
                .optional();
    }

    /** Nombre de pénalités de l'utilisateur depuis {@code since} (chaque pénalité accompagne un blocage). */
    public int countPenaltiesSince(UUID userId, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM point_history
                WHERE user_id = :user AND reason = 'PENALTY' AND created_at >= :since
                """)
                .param("user", userId)
                .param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC))
                .query((rs, i) -> rs.getInt(1))
                .single();
    }
}
