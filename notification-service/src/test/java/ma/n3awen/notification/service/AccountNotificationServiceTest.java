package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.AdminEvents.AdminAlert;
import ma.n3awen.notification.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AccountNotificationServiceTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-06T10:00:00Z");

    private final ProcessedEventStore processedEvents = mock(ProcessedEventStore.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationPusher pusher = mock(NotificationPusher.class);
    private final AccountNotificationService service = new AccountNotificationService(processedEvents, notifications,
            pusher, Clock.fixed(OCCURRED_AT.plusMillis(200), ZoneOffset.UTC));

    private final UUID eventId = UUID.randomUUID();
    private final UUID association = UUID.randomUUID();

    @BeforeEach
    void newEvent() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
    }

    private <T> EventEnvelope<T> event(String type, T data) {
        return new EventEnvelope<>(eventId, type, 1, OCCURRED_AT, null, data);
    }

    @SuppressWarnings("unchecked")
    private List<Notification> saved() {
        ArgumentCaptor<Iterable<Notification>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(notifications).saveAll(captor.capture());
        return (List<Notification>) captor.getValue();
    }

    @Test
    void a_block_tells_the_association_when_it_ends() {
        Instant until = OCCURRED_AT.plusSeconds(24 * 3600);

        service.onBlocked(event("association.blocked", new AssociationBlocked(association, until, 20)));

        var notification = saved().get(0);
        assertThat(saved()).hasSize(1);
        assertThat(notification.getUserId()).isEqualTo(association);
        assertThat(notification.getType()).isEqualTo("association.blocked");
        assertThat(notification.getDonationId()).isNull();
        // L'heure dépend de la base de fuseaux de la JVM (le Maroc a changé plusieurs fois de règle) : on la calcule au
        // lieu de la figer, pour que le test passe aussi bien sur un poste Windows que sur le runner CI.
        String hour = until.atZone(java.time.ZoneId.of("Africa/Casablanca"))
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        assertThat(notification.getMessage()).contains("7 décembre à " + hour).contains("−20 points");
        var push = ArgumentCaptor.forClass(NotificationPush.class);
        verify(pusher).pushToUser(eq(association), push.capture());
        assertThat(push.getValue().type()).isEqualTo("association.blocked");
        assertThat(push.getValue().expireAt()).isEqualTo(until);
    }

    @Test
    void a_repeated_block_alerts_every_admin_listed_in_the_event() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        service.onAdminAlert(event("admin.alert",
                new AdminAlert("REPEATED_BLOCKS", association, "Al Amal", 3, 90, List.of(first, second))));

        var list = saved();
        assertThat(list).extracting(Notification::getUserId).containsExactly(first, second);
        assertThat(list).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo("admin.alert");
            assertThat(n.getMessage()).contains("Al Amal").contains("3 blocages en 90 jours");
        });
        verify(pusher).pushToUser(eq(first), any(NotificationPush.class));
        verify(pusher).pushToUser(eq(second), any(NotificationPush.class));
    }

    @Test
    void an_alert_without_any_active_admin_is_processed_without_notifications() {
        service.onAdminAlert(event("admin.alert",
                new AdminAlert("REPEATED_BLOCKS", association, null, 3, 90, List.of())));

        assertThat(saved()).isEmpty();
        verify(pusher, never()).pushToUser(any(), any());
    }

    @Test
    void the_same_event_delivered_twice_notifies_once() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true, false);
        var blocked = event("association.blocked", new AssociationBlocked(association, OCCURRED_AT, 20));

        service.onBlocked(blocked);
        service.onBlocked(blocked);

        verify(notifications).saveAll(any());
    }

    @Test
    void an_event_without_data_is_rejected_so_it_goes_to_the_dead_letter_topic() {
        assertThatThrownBy(() -> service.onBlocked(event("association.blocked", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
