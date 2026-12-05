package ma.n3awen.notification.service;

import java.time.Clock;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Vide processed_events une fois par jour : la table ne grossit pas sans fin. La durée de conservation
 * (n3awen.processed-events.retention, 7 jours) est celle de la rétention Kafka : un événement plus ancien
 * ne peut plus être livré une seconde fois.
 */
@Component
@Slf4j
public class ProcessedEventsCleanupJob {

    private final ProcessedEventStore store;
    private final Clock clock;
    private final Duration retention;

    public ProcessedEventsCleanupJob(ProcessedEventStore store, Clock clock,
                                     @Value("${n3awen.processed-events.retention:7d}") Duration retention) {
        this.store = store;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${n3awen.processed-events.cleanup-cron:0 30 3 * * *}")
    public void purge() {
        int deleted = store.deleteProcessedBefore(clock.instant().minus(retention));
        if (deleted > 0) {
            log.info("{} événements traités de plus de {} oubliés", deleted, retention);
        }
    }
}
