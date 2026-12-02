package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;

/** Contenus (champ data) des événements liés aux comptes association. */
public final class AssociationEvents {

    /** decision : APPROVED, REJECTED ou MORE_INFO. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssociationVerified(
            UUID associationId,
            String decision,
            String reason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssociationBlocked(
            UUID associationId,
            Instant blockedUntil,
            int penaltyPoints) {
    }

    private AssociationEvents() {
    }
}
