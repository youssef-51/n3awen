package ma.n3awen.notification.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.repository.DonationInfoStore;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Rétention (loi 09-08) : vide chaque jour les notifications de plus de 90 jours (n3awen.notifications.retention),
 * processed_events et les anciens titres de dons : les tables ne grossissent pas sans fin. La durée de conservation
 * (n3awen.processed-events.retention, 7 jours) est celle de la rétention Kafka : un événement plus ancien
 * ne peut plus être livré une seconde fois.
 */
@Component
@Slf4j
public class ProcessedEventsCleanupJob {

    private final ProcessedEventStore store;
    private final DonationInfoStore donationInfo;
    private final NotificationRepository notifications;
    private final Clock clock;
    private final Duration retention;
    private final Duration notificationsRetention;

    public ProcessedEventsCleanupJob(ProcessedEventStore store, DonationInfoStore donationInfo,
                                     NotificationRepository notifications, Clock clock,
                                     @Value("${n3awen.processed-events.retention:7d}") Duration retention,
                                     @Value("${n3awen.notifications.retention:90d}") Duration notificationsRetention) {
        this.store = store;
        this.donationInfo = donationInfo;
        this.notifications = notifications;
        this.clock = clock;
        this.retention = retention;
        this.notificationsRetention = notificationsRetention;
    }

    @Scheduled(cron = "${n3awen.processed-events.cleanup-cron:0 30 3 * * *}")
    public void purge() {
        Instant now = clock.instant();
        int deleted = store.deleteProcessedBefore(now.minus(retention));
        if (deleted > 0) {
            log.info("{} événements traités de plus de {} oubliés", deleted, retention);
        }
        Instant notificationsLimit = now.minus(notificationsRetention);
        int old = notifications.deleteCreatedBefore(notificationsLimit);
        if (old > 0) {
            log.info("{} notifications de plus de {} supprimées", old, notificationsRetention);
        }
        // Les titres de dons servent aux notifications : même durée de conservation qu'elles (90 jours).
        int titles = donationInfo.deleteCreatedBefore(notificationsLimit);
        if (titles > 0) {
            log.info("{} titres de dons de plus de {} oubliés", titles, notificationsRetention);
        }
    }
}
