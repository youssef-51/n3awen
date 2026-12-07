package ma.n3awen.core.reservation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.reservation.model.ReservationStatus;

/**
 * Réservation vue par son association (« Mes collectes », US-14).
 * collectedAt n'est renseignée que pour une collecte confirmée. Le statut est celui d'après l'heure limite : une
 * réservation ACTIVE dont le délai est écoulé est déjà RELEASED, même si le job de libération n'est pas encore passé.
 * disputeStatus : PENDING, ACCEPTED ou REJECTED si l'association a contesté la non-collecte (N3W-51), sinon null.
 * canDispute : le serveur dit si le bouton « j'étais sur place » est permis (libérée, pas déjà contestée, sous 24 h).
 */
public record MyReservationResponse(
        UUID id,
        UUID donationId,
        String donationTitle,
        String donorName,
        BigDecimal weightKg,
        ReservationStatus status,
        Instant reservedAt,
        Instant expiresAt,
        Instant collectedAt,
        String disputeStatus,
        boolean canDispute) {

    public MyReservationResponse withStatus(ReservationStatus newStatus) {
        return new MyReservationResponse(id, donationId, donationTitle, donorName, weightKg, newStatus, reservedAt,
                expiresAt, collectedAt, disputeStatus, canDispute);
    }

    public MyReservationResponse withCanDispute(boolean allowed) {
        return new MyReservationResponse(id, donationId, donationTitle, donorName, weightKg, status, reservedAt,
                expiresAt, collectedAt, disputeStatus, allowed);
    }
}
