package ma.n3awen.notification.service;

import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import ma.n3awen.notification.repository.DonationInfoStore;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ProcessedEventsCleanupJobTest {

    @Test
    void forgets_old_processed_events_and_deletes_notifications_and_donation_titles_after_90_days() {
        var store = Mockito.mock(ProcessedEventStore.class);
        var donationInfo = Mockito.mock(DonationInfoStore.class);
        var notifications = Mockito.mock(NotificationRepository.class);
        var clock = Clock.fixed(Instant.parse("2026-12-14T03:30:00Z"), ZoneOffset.UTC);
        var job = new ProcessedEventsCleanupJob(store, donationInfo, notifications, clock, Duration.ofDays(7), Duration.ofDays(90));

        job.purge();

        verify(store).deleteProcessedBefore(Instant.parse("2026-12-07T03:30:00Z"));
        verify(notifications).deleteCreatedBefore(Instant.parse("2026-09-15T03:30:00Z"));
        verify(donationInfo).deleteCreatedBefore(Instant.parse("2026-09-15T03:30:00Z"));
    }
}
