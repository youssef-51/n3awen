package ma.n3awen.core.shared.event;

import java.util.List;
import java.util.UUID;

/** Contenus (champ data) des événements destinés aux administrateurs. */
public final class AdminEvents {

    /**
     * Alerte pour l'admin : une association vient d'être bloquée pour la {@code blocks}e fois sur {@code windowDays}
     * jours (CDC 6.8). Aucun blocage plus long n'est décidé automatiquement : l'admin juge d'une suspension.
     * {@code recipientIds} : administrateurs actifs à prévenir (notification-service ne connaît pas les comptes).
     */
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
