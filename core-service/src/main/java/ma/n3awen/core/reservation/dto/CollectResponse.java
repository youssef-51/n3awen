package ma.n3awen.core.reservation.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Collecte validée. Les points sont à 0 tant que le ticket des points n'est pas livré. */
public record CollectResponse(UUID reservationId, BigDecimal weightKg, int pointsDonor, int pointsAssociation) {
}
