package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;

/**
 * Don tel que l'association le voit (liste, carte et détail).
 * donorPhone n'est renseigné que dans le détail, et seulement pour l'association qui a réservé le don (US-11).
 */
public record DonationDetailResponse(
        UUID id,
        String title,
        DonationType type,
        int quantity,
        BigDecimal weightKg,
        Instant expireAt,
        DonationStatus status,
        Instant createdAt,
        String description,
        StorageType storage,
        List<String> allergens,
        String photoUrl,
        double latitude,
        double longitude,
        double distanceKm,
        String donorName,
        String donorPhone,
        boolean reservedByMe) {

    /** Copie avec un autre statut (don dont l'heure limite est passée mais pas encore expiré en base). */
    public DonationDetailResponse withStatus(DonationStatus newStatus) {
        return new DonationDetailResponse(id, title, type, quantity, weightKg, expireAt, newStatus, createdAt,
                description, storage, allergens, photoUrl, latitude, longitude, distanceKm, donorName, donorPhone,
                reservedByMe);
    }
}
