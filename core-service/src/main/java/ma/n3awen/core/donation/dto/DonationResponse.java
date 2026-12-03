package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record DonationResponse(
        UUID id,
        String title,
        String type,
        int quantity,
        BigDecimal weightKg,
        Instant expireAt,
        String status,
        Instant createdAt) {
}
