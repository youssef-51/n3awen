package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.notification.dto.DonationPin;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.DonationEvents.DonationCancelled;
import ma.n3awen.notification.event.DonationEvents.DonationCollected;
import ma.n3awen.notification.event.DonationEvents.DonationExpired;
import ma.n3awen.notification.event.DonationEvents.DonationReleased;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.repository.DonationInfoStore;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LifecycleNotificationServiceTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-14T10:15:30Z");

    private final ProcessedEventStore processedEvents = mock(ProcessedEventStore.class);
    private final DonationInfoStore donationInfo = mock(DonationInfoStore.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationPusher pusher = mock(NotificationPusher.class);
    private final LifecycleNotificationService service = new LifecycleNotificationService(
            processedEvents, donationInfo, notifications, pusher,
            Clock.fixed(OCCURRED_AT.plusMillis(300), ZoneOffset.UTC));

    private final UUID eventId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID reservationId = UUID.randomUUID();
    private final UUID donor = UUID.randomUUID();
    private final UUID association = UUID.randomUUID();

    @BeforeEach
    void knownDonation() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        when(donationInfo.titleOf(donationId)).thenReturn(Optional.of("Couscous du restaurant"));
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

    private NotificationPush pushTo(UUID userId) {
        var push = ArgumentCaptor.forClass(NotificationPush.class);
        verify(pusher).pushToUser(eq(userId), push.capture());
        return push.getValue();
    }

    private DonationPin broadcast() {
        var pin = ArgumentCaptor.forClass(DonationPin.class);
        verify(pusher).broadcastDonation(pin.capture());
        return pin.getValue();
    }

    @Test
    void a_reservation_notifies_the_donor_only_and_the_map_sees_the_donation_taken() {
        service.onReserved(event("donation.reserved", new DonationReserved(donationId, reservationId, donor,
                association, OCCURRED_AT.plusSeconds(900))));

        var notification = saved().get(0);
        assertThat(saved()).hasSize(1);
        assertThat(notification.getUserId()).isEqualTo(donor);
        assertThat(notification.getType()).isEqualTo("donation.reserved");
        assertThat(notification.getDonationId()).isEqualTo(donationId);
        assertThat(notification.getMessage()).isEqualTo(
                "Votre don « Couscous du restaurant » a été réservé par une association : elle a 15 min pour venir le récupérer.");
        assertThat(pushTo(donor).donationTitle()).isEqualTo("Couscous du restaurant");
        verify(pusher, never()).pushToUser(eq(association), any());
        assertThat(broadcast().status()).isEqualTo("RESERVED");
    }

    @Test
    void the_demo_ttl_of_one_minute_is_announced_as_one_minute() {
        service.onReserved(event("donation.reserved", new DonationReserved(donationId, reservationId, donor,
                association, OCCURRED_AT.plusSeconds(60))));

        assertThat(saved().get(0).getMessage()).contains("elle a 1 min");
    }

    @Test
    void a_release_notifies_the_donor_and_the_association_and_the_donation_is_back_on_the_map() {
        service.onReleased(event("donation.released", new DonationReleased(donationId, reservationId, donor,
                association, 2)));

        var notifications = saved();
        assertThat(notifications).extracting(Notification::getUserId).containsExactly(donor, association);
        assertThat(notifications.get(0).getMessage()).contains("le don est de nouveau disponible");
        assertThat(notifications.get(1).getMessage()).contains("expiré sans collecte")
                .contains("Non-collectes récentes : 2");
        assertThat(pushTo(association).noShowCount()).isEqualTo(2);
        assertThat(pushTo(donor).noShowCount()).isNull();
        assertThat(broadcast().status()).isEqualTo("AVAILABLE");
    }

    @Test
    void a_collection_notifies_both_with_the_weight_and_the_points_when_there_are_some() {
        service.onCollected(event("donation.collected", new DonationCollected(donationId, reservationId, donor,
                association, new BigDecimal("10.00"), 15, 1)));

        var notifications = saved();
        assertThat(notifications.get(0).getMessage())
                .isEqualTo("Collecte confirmée : votre don « Couscous du restaurant », 10 kg (+15 points).");
        assertThat(notifications.get(1).getMessage()).endsWith("10 kg (+1 point).");
        assertThat(pushTo(donor).points()).isEqualTo(15);
        assertThat(pushTo(donor).weightKg()).isEqualByComparingTo("10");
        assertThat(broadcast().status()).isEqualTo("COLLECTED");
    }

    @Test
    void a_collection_without_points_does_not_mention_points() {
        service.onCollected(event("donation.collected", new DonationCollected(donationId, reservationId, donor,
                association, new BigDecimal("5.5"), 0, 0)));

        assertThat(saved().get(0).getMessage()).isEqualTo(
                "Collecte confirmée : votre don « Couscous du restaurant », 5.5 kg.");
        assertThat(pushTo(donor).points()).isNull();
    }

    @Test
    void an_expired_donation_notifies_the_donor() {
        service.onExpired(event("donation.expired", new DonationExpired(donationId, donor)));

        assertThat(saved()).extracting(Notification::getUserId).containsExactly(donor);
        assertThat(saved().get(0).getMessage())
                .isEqualTo("Votre don « Couscous du restaurant » a expiré sans être collecté.");
        assertThat(broadcast().status()).isEqualTo("EXPIRED");
    }

    @Test
    void a_donor_cancellation_notifies_the_association_that_had_reserved() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, association,
                "DONOR", null)));

        assertThat(saved()).extracting(Notification::getUserId).containsExactly(association);
        verify(pusher, never()).pushToUser(eq(donor), any());
        assertThat(broadcast().status()).isEqualTo("CANCELLED");
    }

    @Test
    void a_donor_cancellation_without_reservation_notifies_nobody_but_updates_the_map() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, null, "DONOR", null)));

        assertThat(saved()).isEmpty();
        assertThat(broadcast().status()).isEqualTo("CANCELLED");
    }

    @Test
    void an_association_cancellation_notifies_the_donor_and_the_donation_is_available_again() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, association,
                "ASSOCIATION", null)));

        assertThat(saved()).extracting(Notification::getUserId).containsExactly(donor);
        assertThat(broadcast().status()).isEqualTo("AVAILABLE");
    }

    @Test
    void a_cancelled_reservation_by_the_association_tells_the_donor_with_its_own_notification_type() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, association,
                "ASSOCIATION", UUID.randomUUID())));

        assertThat(saved()).extracting(Notification::getUserId).containsExactly(donor);
        assertThat(saved().get(0).getType()).isEqualTo("reservation.cancelled");
        assertThat(broadcast().status()).isEqualTo("AVAILABLE");
    }

    @Test
    void a_cancelled_reservation_by_the_donor_tells_the_association_and_the_donation_is_available_again() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, association,
                "DONOR", UUID.randomUUID())));

        assertThat(saved()).extracting(Notification::getUserId).containsExactly(association);
        assertThat(saved().get(0).getType()).isEqualTo("reservation.cancelled");
        assertThat(saved().get(0).getMessage()).contains("a annulé votre réservation")
                .contains("de nouveau disponible");
        verify(pusher, never()).pushToUser(eq(donor), any());
        assertThat(broadcast().status()).isEqualTo("AVAILABLE"); // pas CANCELLED : le don n'est pas annulé
    }

    @Test
    void a_cancelled_donation_keeps_the_donation_cancelled_type() {
        service.onCancelled(event("donation.cancelled", new DonationCancelled(donationId, donor, association,
                "DONOR", null)));

        assertThat(saved().get(0).getType()).isEqualTo("donation.cancelled");
        assertThat(broadcast().status()).isEqualTo("CANCELLED");
    }

    @Test
    void an_unknown_canceller_is_rejected_so_the_event_ends_in_the_dead_letter_topic() {
        assertThatThrownBy(() -> service.onCancelled(event("donation.cancelled",
                new DonationCancelled(donationId, donor, association, "NOBODY", null))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void an_event_without_data_is_rejected() {
        assertThatThrownBy(() -> service.onExpired(this.<DonationExpired>event("donation.expired", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_donation_unknown_to_this_service_still_gets_a_readable_message() {
        UUID older = UUID.randomUUID();
        when(donationInfo.titleOf(older)).thenReturn(Optional.empty());

        service.onExpired(event("donation.expired", new DonationExpired(older, donor)));

        assertThat(saved().get(0).getMessage()).isEqualTo("Votre don a expiré sans être collecté.");
        assertThat(pushTo(donor).donationTitle()).isNull();
    }

    @Test
    void an_event_delivered_twice_is_handled_once() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        service.onExpired(event("donation.expired", new DonationExpired(donationId, donor)));

        verify(notifications, never()).saveAll(any());
        verifyNoInteractions(pusher);
    }
}
