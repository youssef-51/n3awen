package ma.n3awen.core.reservation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Libération des réservations dont le délai est écoulé sans collecte (US-17). */
@Repository
@RequiredArgsConstructor
public class ReservationReleaseRepository {

    /** Réservation qui vient d'être libérée. */
    public record Released(UUID reservationId, UUID donationId, UUID associationId) {
    }

    private final JdbcClient jdbc;

    /**
     * Passe en RELEASED au plus {@code limit} réservations ACTIVE dont expires_at est <= now, en un seul UPDATE.
     * FOR UPDATE SKIP LOCKED : une collecte en cours n'est pas bloquée et deux instances ne se marchent pas dessus ;
     * si la collecte gagne la course, la réservation n'est plus ACTIVE et n'est pas libérée.
     */
    public List<Released> releaseExpired(Instant now, int limit) {
        return jdbc.sql("""
                WITH due AS (
                    SELECT id FROM reservations
                    WHERE status = 'ACTIVE' AND expires_at <= :now
                    ORDER BY expires_at
                    LIMIT :limit
                    FOR UPDATE SKIP LOCKED)
                UPDATE reservations r
                SET status = 'RELEASED'
                FROM due
                WHERE r.id = due.id
                RETURNING r.id, r.donation_id, r.association_id
                """)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .param("limit", limit)
                .query((rs, rowNum) -> new Released(
                        rs.getObject("id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getObject("association_id", UUID.class)))
                .list();
    }

    /**
     * Non-collectes d'une association depuis {@code since} : ses réservations libérées faute de collecte
     * (une annulation volontaire est CANCELLED, pas RELEASED). Sert de compteur pour la pénalité (règle 6.8).
     */
    public int countNoShows(UUID associationId, Instant since) {
        return jdbc.sql("""
                SELECT count(*) FROM reservations
                WHERE association_id = :association AND status = 'RELEASED' AND expires_at > :since
                """)
                .param("association", associationId)
                .param("since", OffsetDateTime.ofInstant(since, ZoneOffset.UTC))
                .query((rs, rowNum) -> rs.getInt(1))
                .single();
    }
}
