package ma.n3awen.notification.dto;

import java.time.Instant;
import java.util.UUID;

/** Notification telle que l'API la renvoie (GET /api/notifications). */
public record NotificationResponse(
        UUID id,
        String type,
        String title,
        String message,
        UUID donationId,
        boolean read,
        Instant createdAt) {
}
