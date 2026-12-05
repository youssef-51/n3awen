package ma.n3awen.notification.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Message poussé sur /user/queue/notifications (STOMP). Texte en français pour le centre de notifications ;
 * le frontend affiche plutôt un texte traduit construit avec distanceM, donationTitle et type.
 * donationCreatedAt sert à mesurer le délai de bout en bout (publication du don -> réception WebSocket).
 */
public record NotificationPush(
        UUID id,
        String type,
        String title,
        String message,
        UUID donationId,
        String donationTitle,
        Integer distanceM,
        double lat,
        double lng,
        Instant expireAt,
        BigDecimal weightKg,
        Instant donationCreatedAt,
        Instant createdAt) {
}
