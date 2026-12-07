package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/** Contenus (champ data) des événements destinés aux administrateurs. */
public final class AdminEvents {

    /** kind : REPEATED_BLOCKS (3 blocages en 90 jours). recipientIds : administrateurs actifs à prévenir. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AdminAlert(
            String kind,
            UUID associationId,
            String associationName,
            int blocks,
            int windowDays,
            List<UUID> recipientIds) {
    }

    private AdminEvents() {
    }
}
