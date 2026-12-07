package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;

/**
 * Don vu par son donateur (« Mes dons »).
 * storage et allergens servent au formulaire de modification (allergens : liste vide si aucun).
 * reservationId, reservationExpiresAt et associationName ne sont renseignés que si une réservation est active :
 * le donateur en a besoin pour saisir le code de collecte.
 * disputeReservationId, disputeAssociationName et disputeReason : une association dit être venue chercher ce don
 * (N3W-51) et attend la réponse du donateur ; null sinon.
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
        StorageType storage,
        List<String> allergens,
        UUID reservationId,
        Instant reservationExpiresAt,
        String associationName,
        UUID disputeReservationId,
        String disputeAssociationName,
        String disputeReason) {

    /** Copie avec un autre statut (don dont l'heure limite est passée mais pas encore expiré en base). */
    public MyDonationResponse withStatus(DonationStatus newStatus) {
        return new MyDonationResponse(id, title, type, quantity, weightKg, expireAt, newStatus, createdAt,
                storage, allergens, reservationId, reservationExpiresAt, associationName, disputeReservationId,
                disputeAssociationName, disputeReason);
    }
}
