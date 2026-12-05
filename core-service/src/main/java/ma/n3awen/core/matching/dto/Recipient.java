package ma.n3awen.core.matching.dto;

import java.util.UUID;

/** Association à prévenir d'un don, avec sa distance au don en mètres (arrondie). */
public record Recipient(UUID associationId, int distanceMeters) {
}
