package ma.n3awen.core.reservation.dto;

import java.time.Instant;
import java.util.UUID;

/** Réclamation en attente de décision, vue par un administrateur. */
public record PendingDisputeResponse(
        UUID reservationId,
        UUID donationId,
        String donationTitle,
        String donorName,
        UUID associationId,
        String associationName,
        String reason,
        Instant disputedAt,
        Instant expiresAt) {
}
