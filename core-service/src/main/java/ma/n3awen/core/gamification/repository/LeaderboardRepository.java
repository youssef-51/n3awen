package ma.n3awen.core.gamification.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.dto.LeaderboardEntry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Classement du mois (US-26), en lecture seule. Le classement se « remet à zéro le 1er » sans aucun traitement :
 * il additionne les lignes de point_history datées du mois demandé, donc un nouveau mois repart de zéro et les
 * mois passés restent consultables. Seuls comptent les comptes ACTIVE (donateurs et associations) ayant plus de 0
 * point net ce mois-ci (les pénalités sont retranchées).
 */
@Repository
@RequiredArgsConstructor
public class LeaderboardRepository {

    private final JdbcClient jdbc;

    /**
     * Le top {@code limit} (les ex æquo partagent le rang, donc une égalité au dernier rang peut dépasser la limite)
     * et, en plus, la ligne de {@code me} si elle est classée. {@code quartier} null = classement global ; sinon
     * comparaison sans tenir compte de la casse. Trié par rang puis par nom.
     */
    public List<LeaderboardEntry> topAndMe(OffsetDateTime from, OffsetDateTime to, String quartier, int limit, UUID me) {
        return jdbc.sql("""
                WITH scores AS (
                    SELECT u.id, u.name, u.quartier, u.type, sum(ph.points) AS points
                    FROM point_history ph JOIN users u ON u.id = ph.user_id
                    WHERE ph.created_at >= :from AND ph.created_at < :to
                      AND u.status = 'ACTIVE' AND u.type IN ('DONOR', 'ASSOCIATION')
                      AND (CAST(:quartier AS text) IS NULL OR lower(u.quartier) = lower(CAST(:quartier AS text)))
                    GROUP BY u.id, u.name, u.quartier, u.type
                    HAVING sum(ph.points) > 0
                ), ranked AS (
                    SELECT *, rank() OVER (ORDER BY points DESC) AS rank FROM scores
                )
                SELECT id, name, quartier, type, points, rank FROM ranked
                WHERE rank <= :limit OR id = :me
                ORDER BY rank, name
                """)
                .param("from", from)
                .param("to", to)
                .param("quartier", quartier)
                .param("limit", limit)
                .param("me", me)
                .query((rs, i) -> new LeaderboardEntry(rs.getInt("rank"), rs.getString("name"),
                        rs.getString("quartier"), rs.getString("type"), rs.getInt("points"),
                        rs.getObject("id", UUID.class).equals(me)))
                .list();
    }
}
