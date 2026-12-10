package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/** Contenus (champ data) des événements de gamification (US-26). */
public final class GamificationEvents {

    /** Un badge vient d'être débloqué. Un événement par badge. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BadgeEarned(UUID userId, String badgeCode, String badgeName, Integer thresholdKg) {
    }

    private GamificationEvents() {
    }
}
