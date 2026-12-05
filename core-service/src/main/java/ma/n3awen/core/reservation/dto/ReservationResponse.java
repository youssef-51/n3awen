package ma.n3awen.core.reservation.dto;

import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.reservation.model.ReservationStatus;

/**
 * Réservation vue par l'association.
 * pickupCode : code à 6 chiffres, renvoyé à la création seulement (la base ne garde que son hash).
 * Il est null quand on relit la réservation, y compris si la même Idempotency-Key est rejouée.
 */
public record ReservationResponse(
        UUID id,
        UUID donationId,
        ReservationStatus status,
        Instant reservedAt,
        Instant expiresAt,
        String pickupCode) {
}
