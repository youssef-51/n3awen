package ma.n3awen.core.reservation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.PendingDisputeResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Accès SQL de la réclamation « j'étais sur place » (N3W-51). */
@Repository
@RequiredArgsConstructor
public class ReservationDisputeRepository {

    /** Réservation contestée, avec le don, son donateur et l'association. disputeStatus : null si jamais contestée. */
    public record Target(
            UUID id,
            UUID donationId,
            String donationTitle,
            UUID donorId,
            UUID associationId,
            String associationName,
            ReservationStatus status,
            Instant expiresAt,
            String disputeStatus,
            String disputeReason) {
    }

    private final JdbcClient jdbc;

    /** Lit la réservation en la verrouillant : deux réponses (donateur, admin) ne se marchent pas dessus. */
    public Optional<Target> findForUpdate(UUID reservationId) {
        return jdbc.sql("""
                SELECT r.id, r.donation_id, d.title, d.donor_id, r.association_id, a.name AS association_name,
                       r.status, r.expires_at, r.dispute_status, r.dispute_reason
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                JOIN users a ON a.id = r.association_id
                WHERE r.id = :id
                FOR UPDATE OF r
                """)
                .param("id", reservationId)
                .query((rs, rowNum) -> new Target(
                        rs.getObject("id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("donor_id", UUID.class),
                        rs.getObject("association_id", UUID.class),
                        rs.getString("association_name"),
                        ReservationStatus.valueOf(rs.getString("status")),
                        rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                        rs.getString("dispute_status"),
                        rs.getString("dispute_reason")))
                .optional();
    }

    public void markDisputed(UUID reservationId, String reason, Instant now) {
        jdbc.sql("""
                UPDATE reservations
                SET dispute_status = 'PENDING', disputed_at = :now, dispute_reason = :reason
                WHERE id = :id
                """)
                .param("id", reservationId)
                .param("reason", reason)
                .param("now", at(now))
                .update();
    }

    /** RELEASED -> COLLECTED, réclamation ACCEPTED. decidedBy : DONOR ou ADMIN. */
    public void markAccepted(UUID reservationId, String decidedBy, Instant now) {
        jdbc.sql("""
                UPDATE reservations
                SET status = 'COLLECTED', collected_at = :now, dispute_status = 'ACCEPTED',
                    dispute_resolved_at = :now, dispute_resolved_by = :by
                WHERE id = :id
                """)
                .param("id", reservationId)
                .param("by", decidedBy)
                .param("now", at(now))
                .update();
    }

    /** Réclamation REJECTED : la réservation reste RELEASED, la non-collecte est maintenue. */
    public void markRejected(UUID reservationId, String decidedBy, Instant now) {
        jdbc.sql("""
                UPDATE reservations
                SET dispute_status = 'REJECTED', dispute_resolved_at = :now, dispute_resolved_by = :by
                WHERE id = :id
                """)
                .param("id", reservationId)
                .param("by", decidedBy)
                .param("now", at(now))
                .update();
    }

    /** Réclamations en attente, les plus anciennes d'abord. */
    public List<PendingDisputeResponse> listPending(int size, int offset) {
        return jdbc.sql("""
                SELECT r.id, r.donation_id, d.title, u.name AS donor_name, r.association_id, a.name AS association_name,
                       r.dispute_reason, r.disputed_at, r.expires_at
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = d.donor_id
                JOIN users a ON a.id = r.association_id
                WHERE r.dispute_status = 'PENDING'
                ORDER BY r.disputed_at, r.id
                LIMIT :size OFFSET :offset
                """)
                .param("size", size)
                .param("offset", offset)
                .query((rs, rowNum) -> new PendingDisputeResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getString("title"),
                        rs.getString("donor_name"),
                        rs.getObject("association_id", UUID.class),
                        rs.getString("association_name"),
                        rs.getString("dispute_reason"),
                        rs.getObject("disputed_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("expires_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    public long countPending() {
        return jdbc.sql("SELECT count(*) FROM reservations WHERE dispute_status = 'PENDING'")
                .query((rs, rowNum) -> rs.getLong(1))
                .single();
    }

    private static OffsetDateTime at(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
