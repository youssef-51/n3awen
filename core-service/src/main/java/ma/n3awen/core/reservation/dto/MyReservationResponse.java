package ma.n3awen.core.reservation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.reservation.model.ReservationStatus;

/**
 * Réservation vue par son association (« Mes collectes », US-14).
 * collectedAt n'est renseignée que pour une collecte confirmée. Le statut est celui d'après l'heure limite : une
 * réservation ACTIVE dont le délai est écoulé est déjà RELEASED, même si le job de libération n'est pas encore passé.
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
        Instant collectedAt) {

    public MyReservationResponse withStatus(ReservationStatus newStatus) {
        return new MyReservationResponse(id, donationId, donationTitle, donorName, weightKg, newStatus, reservedAt,
                expiresAt, collectedAt);
    }
}
