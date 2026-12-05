package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;

/**
 * Don vu par son donateur (« Mes dons »).
 * reservationId, reservationExpiresAt et associationName ne sont renseignés que si une réservation est active :
 * le donateur en a besoin pour saisir le code de collecte.
 */
public record MyDonationResponse(
        UUID id,
        String title,
        DonationType type,
        int quantity,
        BigDecimal weightKg,
        Instant expireAt,
        DonationStatus status,
        Instant createdAt,
        UUID reservationId,
        Instant reservationExpiresAt,
        String associationName) {

    /** Copie avec un autre statut (don dont l'heure limite est passée mais pas encore expiré en base). */
    public MyDonationResponse withStatus(DonationStatus newStatus) {
        return new MyDonationResponse(id, title, type, quantity, weightKg, expireAt, newStatus, createdAt,
                reservationId, reservationExpiresAt, associationName);
    }
}
