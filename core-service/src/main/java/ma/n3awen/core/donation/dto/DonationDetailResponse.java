package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;

/** Don tel que l'association le voit (liste et carte). */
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
        String donorName) {
}
