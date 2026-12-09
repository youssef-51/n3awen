package ma.n3awen.core.shared.event;

import java.util.List;
import java.util.UUID;

/**
 * Contenus (champ data) des événements de modération (US-28). Ajouter un champ ne change pas la version.
 * Aucun email ni téléphone, et jamais le motif de l'admin ni l'identité de celui qui signale.
 */
public final class ModerationEvents {

    /** action : HIDDEN, RESTORED ou DELETED. decidedBy : SYSTEM (3 signalements) ou ADMIN. */
    public record DonationModerated(
            UUID donationId,
            String donationTitle,
            UUID donorId,
            String action,
            String decidedBy,
            List<UUID> adminIds) {
    }

    /** decision : ACCEPTED ou REJECTED. Un événement par signalement traité. */
    public record ReportDecided(
            UUID reportId,
            UUID donationId,
            String donationTitle,
            UUID reporterId,
            String decision) {
    }

    private ModerationEvents() {
    }
}
