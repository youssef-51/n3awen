package ma.n3awen.notification.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.dto.DonationPin;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.DonationEvents.DonationCreated;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * US-21 (N3W-30) : un nouveau don prévient les associations proches (diagramme 03).
 *
 * <p>Pour chaque événement donation.created : une notification enregistrée par destinataire (connecté ou non),
 * dans la même transaction que la marque « événement traité » (idempotence). Les messages WebSocket partent
 * après le commit, jamais avant : on ne pousse que ce qui est enregistré.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DonationNotificationService {

    static final String TYPE = "donation.created";
    static final String TITLE = "Nouveau don";
    static final String STATUS_AVAILABLE = "AVAILABLE";

    private final ProcessedEventStore processedEvents;
    private final NotificationRepository notifications;
    private final NotificationPusher pusher;
    private final MeterRegistry meters;
    private final Clock clock;

    @Transactional
    public void onDonationCreated(EventEnvelope<DonationCreated> event) {
        if (!processedEvents.markProcessed(event.eventId())) {
            log.debug("Événement {} déjà traité, ignoré", event.eventId());
            return;
        }
        DonationCreated donation = event.data();
        Instant now = clock.instant();

        // Destinataires dans l'ordre de proximité ; sans distance si l'événement vient d'un ancien core-service.
        Map<UUID, Integer> recipients = recipients(donation);
        List<Notification> created = new ArrayList<>();
        List<NotificationPush> pushes = new ArrayList<>();
        List<UUID> userIds = new ArrayList<>();
        recipients.forEach((userId, distanceM) -> {
            var notification = new Notification(UUID.randomUUID(), userId, TYPE, TITLE,
                    message(donation.title(), distanceM), donation.donationId(), now);
            created.add(notification);
            userIds.add(userId);
            pushes.add(new NotificationPush(notification.getId(), TYPE, TITLE, notification.getMessage(),
                    donation.donationId(), donation.title(), distanceM, donation.lat(), donation.lng(),
                    donation.expireAt(), donation.weightKg(), event.occurredAt(), now));
        });
        notifications.saveAll(created);

        var pin = new DonationPin(donation.donationId(), STATUS_AVAILABLE, donation.lat(), donation.lng(),
                donation.expireAt());
        afterCommit(() -> {
            for (int i = 0; i < pushes.size(); i++) {
                try {
                    pusher.pushToUser(userIds.get(i), pushes.get(i));
                } catch (RuntimeException e) {
                    // Déjà enregistrée : l'association la verra à sa prochaine connexion.
                    log.warn("Notification {} non poussée en direct : {}", pushes.get(i).id(), e.toString());
                }
            }
            try {
                pusher.broadcastDonation(pin);
            } catch (RuntimeException e) {
                log.warn("Pin du don {} non diffusé : {}", pin.donationId(), e.toString());
            }
            recordDelay(event.occurredAt());
        });
    }

    static String message(String donationTitle, Integer distanceM) {
        String where = distanceM == null ? "près de chez vous" : "à " + DistanceFormatter.format(distanceM);
        return "Nouveau don " + where + " : " + donationTitle;
    }

    private static Map<UUID, Integer> recipients(DonationCreated donation) {
        Map<UUID, Integer> result = new LinkedHashMap<>();
        if (donation.recipients() != null) {
            donation.recipients().forEach(r -> result.putIfAbsent(r.associationId(), r.distanceM()));
        }
        if (donation.recipientIds() != null) {
            donation.recipientIds().forEach(id -> result.putIfAbsent(id, null));
        }
        return result;
    }

    /** Délai publication du don -> envoi WebSocket côté serveur (objectif : p95 sous 2 s avec le trajet réseau). */
    private void recordDelay(Instant occurredAt) {
        if (occurredAt != null) {
            Timer.builder("notification.delivery.delay")
                    .description("Délai entre la publication d'un don et l'envoi de la notification WebSocket")
                    .publishPercentiles(0.5, 0.95, 0.99)
                    .register(meters)
                    .record(Duration.between(occurredAt, clock.instant()));
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
