package ma.n3awen.notification.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.AdminEvents.AdminAlert;
import ma.n3awen.notification.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * N3W-28 : le blocage prévient l'association avec la date de fin (association.blocked) ; la récidive prévient les
 * administrateurs (admin.alert, un message par administrateur actif listé dans l'événement).
 * Même principe que les autres notifications : enregistrement et marque « événement traité » dans une seule
 * transaction, message WebSocket après le commit. Ces notifications n'ont pas de don.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountNotificationService {

    private static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM 'à' HH:mm", Locale.FRENCH)
            .withZone(MOROCCO);

    private final ProcessedEventStore processedEvents;
    private final NotificationRepository notifications;
    private final NotificationPusher pusher;
    private final Clock clock;

    @Transactional
    public void onBlocked(EventEnvelope<AssociationBlocked> event) {
        AssociationBlocked d = data(event);
        String text = "Vos réservations sont bloquées jusqu'au " + WHEN.format(d.blockedUntil()) + " après 3 non-collectes ("
                + "−" + d.penaltyPoints() + " points). Le blocage se lève seul à cette date.";
        deliver(event, Topics.ASSOCIATION_BLOCKED, List.of(d.associationId()), "Réservations bloquées", text,
                d.blockedUntil());
    }

    @Transactional
    public void onAdminAlert(EventEnvelope<AdminAlert> event) {
        AdminAlert d = data(event);
        String name = d.associationName() == null || d.associationName().isBlank() ? "Une association"
                : "L'association « " + d.associationName() + " »";
        String text = name + " atteint " + d.blocks() + " blocages en " + d.windowDays()
                + " jours. Aucun nouveau blocage automatique : décidez d'une éventuelle suspension.";
        List<UUID> admins = d.recipientIds() == null ? List.of() : d.recipientIds();
        deliver(event, Topics.ADMIN_ALERT, admins, "Association à examiner", text, null);
    }

    private void deliver(EventEnvelope<?> event, String type, List<UUID> recipients, String title, String text,
                         Instant until) {
        if (!processedEvents.markProcessed(event.eventId())) {
            log.debug("Événement {} déjà traité, ignoré", event.eventId());
            return;
        }
        Instant now = clock.instant();
        List<Notification> created = new ArrayList<>();
        List<NotificationPush> pushes = new ArrayList<>();
        for (UUID userId : recipients) {
            var notification = new Notification(UUID.randomUUID(), userId, type, title, text, null, now);
            created.add(notification);
            pushes.add(new NotificationPush(notification.getId(), type, title, text, null, null, null, null, null,
                    until, null, null, now, null, null));
        }
        notifications.saveAll(created);

        AfterCommit.run(() -> {
            for (int i = 0; i < pushes.size(); i++) {
                try {
                    pusher.pushToUser(created.get(i).getUserId(), pushes.get(i));
                } catch (RuntimeException e) {
                    // Déjà enregistrée : l'utilisateur la verra à sa prochaine connexion.
                    log.warn("Notification {} non poussée en direct : {}", pushes.get(i).id(), e.toString());
                }
            }
        });
    }

    private static <T> T data(EventEnvelope<T> event) {
        if (event.data() == null) {
            throw new IllegalArgumentException("Événement " + event.eventId() + " sans données");
        }
        return event.data();
    }
}
