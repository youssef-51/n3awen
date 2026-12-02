package ma.n3awen.core.shared.event;

import java.time.Instant;
import java.util.UUID;

/** Contenus (champ data) des événements liés aux comptes association. */
public final class AssociationEvents {

    /** decision : APPROVED, REJECTED ou MORE_INFO. */
    public record AssociationVerified(
            UUID associationId,
            String decision,
            String reason) {
    }

    public record AssociationBlocked(
            UUID associationId,
            Instant blockedUntil,
            int penaltyPoints) {
    }

    private AssociationEvents() {
    }
}
