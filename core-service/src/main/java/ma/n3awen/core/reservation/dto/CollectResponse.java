package ma.n3awen.core.reservation.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Collecte validée, avec les points crédités au donateur (poids × 10) et à l'association (poids × 5). */
public record CollectResponse(UUID reservationId, BigDecimal weightKg, int pointsDonor, int pointsAssociation) {
}
