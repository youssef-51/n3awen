package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/** Contenus (champ data) des événements de modération des dons (US-28). */
public final class ModerationEvents {

    /**
     * action : HIDDEN, RESTORED ou DELETED. decidedBy : SYSTEM (masquage automatique après plusieurs signalements)
     * ou ADMIN. adminIds : administrateurs actifs à prévenir, renseigné seulement pour un masquage automatique.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationModerated(
            UUID donationId,
            String donationTitle,
            UUID donorId,
            String action,
            String decidedBy,
            List<UUID> adminIds) {
    }

    /** decision : ACCEPTED ou REJECTED. Prévient celui qui avait signalé. */
    @JsonIgnoreProperties(ignoreUnknown = true)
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
