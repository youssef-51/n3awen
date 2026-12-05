package ma.n3awen.notification.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.notification.dto.DonationPin;
import ma.n3awen.notification.dto.NotificationPush;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Envoi des messages WebSocket (STOMP). Un utilisateur hors ligne ne reçoit rien ici : sa notification est déjà
 * enregistrée en base et il la retrouve à la reconnexion (GET /api/notifications).
 */
@Component
@RequiredArgsConstructor
public class NotificationPusher {

    static final String USER_QUEUE = "/queue/notifications";
    static final String DONATIONS_TOPIC = "/topic/donations";

    private final SimpMessagingTemplate messaging;

    /** Notification personnelle : destination finale /user/queue/notifications de cet utilisateur. */
    public void pushToUser(UUID userId, NotificationPush push) {
        messaging.convertAndSendToUser(userId.toString(), USER_QUEUE, push);
    }

    /** Pin « nouveau don » pour la carte de toutes les associations connectées. */
    public void broadcastDonation(DonationPin pin) {
        messaging.convertAndSend(DONATIONS_TOPIC, pin);
    }
}
