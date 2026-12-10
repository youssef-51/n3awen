package ma.n3awen.core.shared.event;

import java.util.UUID;

/** Contenus (champ data) des événements de gamification (US-26). Ajouter un champ ne change pas la version. */
public final class GamificationEvents {

    /** Un badge vient d'être débloqué par la collecte. Un événement par badge. Ni email ni téléphone. */
    public record BadgeEarned(UUID userId, String badgeCode, String badgeName, int thresholdKg) {
    }

    private GamificationEvents() {
    }
}
