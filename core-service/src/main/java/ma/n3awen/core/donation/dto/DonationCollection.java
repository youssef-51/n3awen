package ma.n3awen.core.donation.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Ce que le module réservation apprend du don quand la collecte est confirmée (événement donation.collected). */
public record DonationCollection(UUID donorId, BigDecimal weightKg) {
}
