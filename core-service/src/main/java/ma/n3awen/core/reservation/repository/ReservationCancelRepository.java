package ma.n3awen.core.reservation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.model.ReservationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Accès SQL de l'annulation d'une réservation (US-20). */
@Repository
@RequiredArgsConstructor
public class ReservationCancelRepository {

    /** Réservation à annuler, avec le donateur du don. */
    public record Target(
            UUID id,
            UUID donationId,
            UUID associationId,
            UUID donorId,
            ReservationStatus status,
            Instant expiresAt) {
    }

    private final JdbcClient jdbc;

    /**
     * Lit la réservation en la verrouillant jusqu'à la fin de la transaction : une annulation, une collecte et le
     * job de libération (SKIP LOCKED) ne se marchent pas dessus.
     */
    public Optional<Target> findForCancel(UUID reservationId) {
        return jdbc.sql("""
                SELECT r.id, r.donation_id, r.association_id, d.donor_id, r.status, r.expires_at
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                WHERE r.id = :id
                FOR UPDATE OF r
                """)
                .param("id", reservationId)
                .query((rs, rowNum) -> new Target(
                        rs.getObject("id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getObject("association_id", UUID.class),
                        rs.getObject("donor_id", UUID.class),
                        ReservationStatus.valueOf(rs.getString("status")),
                        rs.getObject("expires_at", OffsetDateTime.class).toInstant()))
                .optional();
    }

    /** Réservation ACTIVE -> CANCELLED. @return false si elle n'était plus ACTIVE. */
    public boolean markCancelled(UUID reservationId) {
        return jdbc.sql("UPDATE reservations SET status = 'CANCELLED' WHERE id = :id AND status = 'ACTIVE'")
                .param("id", reservationId)
                .update() == 1;
    }
}
