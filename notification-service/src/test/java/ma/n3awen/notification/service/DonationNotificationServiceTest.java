package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.notification.dto.DonationPin;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.DonationEvents.DonationCreated;
import ma.n3awen.notification.event.DonationEvents.DonationWidened;
import ma.n3awen.notification.event.DonationEvents.RecipientDistance;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonationNotificationServiceTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-14T10:15:30Z");
    private static final Instant NOW = OCCURRED_AT.plusMillis(450);

    private final ProcessedEventStore processedEvents = mock(ProcessedEventStore.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationPusher pusher = mock(NotificationPusher.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final DonationNotificationService service = new DonationNotificationService(
            processedEvents, notifications, pusher, meters, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID eventId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID near = UUID.randomUUID();
    private final UUID far = UUID.randomUUID();

    private EventEnvelope<DonationCreated> event(List<UUID> ids, List<RecipientDistance> recipients) {
        return new EventEnvelope<>(eventId, "donation.created", 1, OCCURRED_AT, null,
                new DonationCreated(donationId, UUID.randomUUID(), "Couscous du restaurant", "PLAT",
                        new BigDecimal("10.0"), OCCURRED_AT.plusSeconds(3 * 3600), 31.6258, -7.9891, ids, recipients));
    }

    @SuppressWarnings("unchecked")
    private List<Notification> savedNotifications() {
        ArgumentCaptor<Iterable<Notification>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(notifications).saveAll(captor.capture());
        return (List<Notification>) captor.getValue();
    }

    @Test
    void each_recipient_gets_a_saved_notification_with_the_distance_and_a_live_push() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(near, far),
                List.of(new RecipientDistance(near, 800), new RecipientDistance(far, 3300))));

        var saved = savedNotifications();
        assertThat(saved).extracting(Notification::getUserId).containsExactly(near, far);
        assertThat(saved.get(0).getMessage()).isEqualTo("Nouveau don à 800 m : Couscous du restaurant");
        assertThat(saved.get(1).getMessage()).isEqualTo("Nouveau don à 3,3 km : Couscous du restaurant");
        assertThat(saved).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo("donation.created");
            assertThat(n.getDonationId()).isEqualTo(donationId);
            assertThat(n.isRead()).isFalse();
            assertThat(n.getCreatedAt()).isEqualTo(NOW);
        });
        var push = ArgumentCaptor.forClass(NotificationPush.class);
        verify(pusher).pushToUser(eq(near), push.capture());
        assertThat(push.getValue().distanceM()).isEqualTo(800);
        assertThat(push.getValue().donationId()).isEqualTo(donationId);
        assertThat(push.getValue().donationCreatedAt()).isEqualTo(OCCURRED_AT); // pour mesurer le délai côté navigateur
        verify(pusher).pushToUser(eq(far), any(NotificationPush.class));
    }

    @Test
    void the_map_pin_is_broadcast_once_without_personal_data() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(near, far),
                List.of(new RecipientDistance(near, 800), new RecipientDistance(far, 3300))));

        var pin = ArgumentCaptor.forClass(DonationPin.class);
        verify(pusher).broadcastDonation(pin.capture());
        assertThat(pin.getValue().donationId()).isEqualTo(donationId);
        assertThat(pin.getValue().status()).isEqualTo("AVAILABLE");
        assertThat(pin.getValue().lat()).isEqualTo(31.6258);
    }

    @Test
    void a_redelivered_event_is_ignored_completely() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        service.onDonationCreated(event(List.of(near), List.of(new RecipientDistance(near, 800))));

        verify(notifications, never()).saveAll(any());
        verifyNoInteractions(pusher);
    }

    @Test
    void an_event_without_distances_still_notifies_the_recipient_ids() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(near), null)); // ancien core-service

        var saved = savedNotifications();
        assertThat(saved).extracting(Notification::getUserId).containsExactly(near);
        assertThat(saved.get(0).getMessage()).isEqualTo("Nouveau don près de chez vous : Couscous du restaurant");
    }

    @Test
    void a_recipient_listed_twice_is_notified_once() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(near, near),
                List.of(new RecipientDistance(near, 800), new RecipientDistance(near, 800))));

        assertThat(savedNotifications()).hasSize(1);
    }

    @Test
    void a_donation_without_recipients_saves_nothing_but_still_updates_the_maps() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(), List.of()));

        assertThat(savedNotifications()).isEmpty();
        verify(pusher, never()).pushToUser(any(), any());
        verify(pusher).broadcastDonation(any(DonationPin.class));
    }

    @Test
    void a_failed_live_push_does_not_stop_the_other_recipients_or_the_pin() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        doThrow(new IllegalStateException("broker")).when(pusher).pushToUser(eq(near), any());

        service.onDonationCreated(event(List.of(near, far),
                List.of(new RecipientDistance(near, 800), new RecipientDistance(far, 3300))));

        verify(pusher).pushToUser(eq(far), any(NotificationPush.class));
        verify(pusher).broadcastDonation(any(DonationPin.class));
    }

    @Test
    void the_delivery_delay_is_recorded() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationCreated(event(List.of(near), List.of(new RecipientDistance(near, 800))));

        var timer = meters.get("notification.delivery.delay").timer();
        assertThat(timer.count()).isEqualTo(1);
        assertThat(timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS)).isEqualTo(450.0);
    }

    // ---- US-24 : rayon élargi

    private EventEnvelope<DonationWidened> widenedEvent(List<UUID> ids, List<RecipientDistance> recipients) {
        return new EventEnvelope<>(eventId, "donation.widened", 1, OCCURRED_AT, null,
                new DonationWidened(donationId, 10, ids, "Couscous du restaurant", "PLAT", new BigDecimal("10.0"),
                        OCCURRED_AT.plusSeconds(3 * 3600), 31.6258, -7.9891, recipients));
    }

    @Test
    void a_widened_donation_notifies_only_the_new_associations_with_their_distance() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationWidened(widenedEvent(List.of(near, far),
                List.of(new RecipientDistance(near, 6200), new RecipientDistance(far, 9100))));

        var saved = savedNotifications();
        assertThat(saved).extracting(Notification::getUserId).containsExactly(near, far);
        assertThat(saved.get(0).getMessage())
                .isEqualTo("Don toujours disponible à 6,2 km : Couscous du restaurant");
        assertThat(saved.get(1).getMessage())
                .isEqualTo("Don toujours disponible à 9,1 km : Couscous du restaurant");
        assertThat(saved).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo("donation.widened");
            assertThat(n.getDonationId()).isEqualTo(donationId);
            assertThat(n.isRead()).isFalse();
        });
        var push = ArgumentCaptor.forClass(NotificationPush.class);
        verify(pusher).pushToUser(eq(near), push.capture());
        assertThat(push.getValue().type()).isEqualTo("donation.widened");
        assertThat(push.getValue().donationTitle()).isEqualTo("Couscous du restaurant");
        assertThat(push.getValue().distanceM()).isEqualTo(6200);
        assertThat(push.getValue().lat()).isEqualTo(31.6258);
        verify(pusher).pushToUser(eq(far), any(NotificationPush.class));
    }

    @Test
    void a_widened_donation_is_never_broadcast_to_every_connected_association() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationWidened(widenedEvent(List.of(near), List.of(new RecipientDistance(near, 6200))));

        verify(pusher, never()).broadcastDonation(any(DonationPin.class));
    }

    @Test
    void a_redelivered_widened_event_is_ignored_completely() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        service.onDonationWidened(widenedEvent(List.of(near), List.of(new RecipientDistance(near, 6200))));

        verify(notifications, never()).saveAll(any());
        verifyNoInteractions(pusher);
    }

    @Test
    void a_widened_donation_without_new_associations_saves_and_pushes_nothing() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationWidened(widenedEvent(List.of(), List.of()));

        verify(notifications, never()).saveAll(any());
        verify(pusher, never()).pushToUser(any(), any());
    }

    @Test
    void a_widened_event_without_distances_still_notifies_the_recipient_ids() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);

        service.onDonationWidened(widenedEvent(List.of(near), null));

        assertThat(savedNotifications().get(0).getMessage())
                .isEqualTo("Don toujours disponible près de chez vous : Couscous du restaurant");
    }
}
