package ma.n3awen.notification.service;

import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ProcessedEventsCleanupJobTest {

    @Test
    void forgets_events_processed_before_the_retention_period() {
        var store = Mockito.mock(ProcessedEventStore.class);
        var clock = Clock.fixed(Instant.parse("2026-12-14T03:30:00Z"), ZoneOffset.UTC);
        var job = new ProcessedEventsCleanupJob(store, clock, Duration.ofDays(7));

        job.purge();

        verify(store).deleteProcessedBefore(Instant.parse("2026-12-07T03:30:00Z"));
    }
}
