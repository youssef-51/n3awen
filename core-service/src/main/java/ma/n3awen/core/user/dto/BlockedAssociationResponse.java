package ma.n3awen.core.user.dto;

import java.time.Instant;
import java.util.UUID;

/** Association dont les réservations sont bloquées, telle que l'admin la voit dans « Blocages ». */
public record BlockedAssociationResponse(UUID id, String name, Instant blockedUntil, int recentBlocks) {
}
