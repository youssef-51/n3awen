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
import ma.n3awen.notification.event.GamificationEvents.BadgeEarned;
import ma.n3awen.notification.event.ModerationEvents.DonationModerated;
import ma.n3awen.notification.event.ModerationEvents.ReportDecided;
import ma.n3awen.notification.event.ReservationEvents.DisputeResolved;
import ma.n3awen.notification.event.ReservationEvents.ReservationDisputed;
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

    // ---- N3W-51 : réclamation « j'étais sur place »

    private final UUID donor = UUID.randomUUID();
    private final UUID donation = UUID.randomUUID();
    private final UUID reservation = UUID.randomUUID();

    @Test
    void a_dispute_asks_the_donor_to_confirm() {
        service.onDisputed(event("reservation.disputed",
                new ReservationDisputed(reservation, donation, "Couscous", donor, association, "Al Amal")));

        var list = saved();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getUserId()).isEqualTo(donor);
        assertThat(list.get(0).getType()).isEqualTo("reservation.disputed");
        assertThat(list.get(0).getMessage()).contains("Al Amal").contains("Couscous").contains("confirmez-vous");
        verify(pusher).pushToUser(eq(donor), any(NotificationPush.class));
    }

    @Test
    void a_dispute_without_an_association_name_still_reads_well() {
        service.onDisputed(event("reservation.disputed",
                new ReservationDisputed(reservation, donation, "Couscous", donor, association, null)));

        assertThat(saved().get(0).getMessage()).startsWith("Une association dit être venue");
    }

    @Test
    void a_donor_confirmation_tells_only_the_association_and_mentions_the_refund() {
        service.onDisputeResolved(event("reservation.dispute_resolved", new DisputeResolved(reservation, donation,
                "Couscous", donor, association, "ACCEPTED", "DONOR", true)));

        var list = saved();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getUserId()).isEqualTo(association);
        assertThat(list.get(0).getType()).isEqualTo("reservation.dispute_resolved");
        assertThat(list.get(0).getMessage()).contains("Le donateur").contains("collecte est enregistrée")
                .contains("pénalité est annulée");
    }

    @Test
    void an_acceptance_without_penalty_does_not_mention_a_refund() {
        service.onDisputeResolved(event("reservation.dispute_resolved", new DisputeResolved(reservation, donation,
                "Couscous", donor, association, "ACCEPTED", "DONOR", false)));

        assertThat(saved().get(0).getMessage()).doesNotContain("pénalité");
    }

    @Test
    void a_donor_refusal_tells_the_association_the_no_show_is_kept() {
        service.onDisputeResolved(event("reservation.dispute_resolved", new DisputeResolved(reservation, donation,
                "Couscous", donor, association, "REJECTED", "DONOR", false)));

        var list = saved();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getUserId()).isEqualTo(association);
        assertThat(list.get(0).getMessage()).contains("refusé").contains("non-collecte est maintenue");
    }

    @Test
    void an_admin_decision_tells_both_the_association_and_the_donor() {
        service.onDisputeResolved(event("reservation.dispute_resolved", new DisputeResolved(reservation, donation,
                "Couscous", donor, association, "REJECTED", "ADMIN", false)));

        var list = saved();
        assertThat(list).extracting(Notification::getUserId).containsExactly(association, donor);
        assertThat(list.get(0).getMessage()).startsWith("Un administrateur");
        verify(pusher).pushToUser(eq(association), any(NotificationPush.class));
        verify(pusher).pushToUser(eq(donor), any(NotificationPush.class));
    }

    private final UUID donationId = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();

    @Test
    void an_automatic_hiding_tells_the_donor_and_alerts_every_admin() {
        service.onDonationModerated(event("donation.moderated", new DonationModerated(donationId, "Couscous", donor,
                "HIDDEN", "SYSTEM", List.of(admin))));

        var list = saved();
        assertThat(list).extracting(Notification::getUserId).containsExactly(donor, admin);
        assertThat(list).extracting(Notification::getType).containsOnly("donation.hidden");
        assertThat(list).extracting(Notification::getDonationId).containsOnly(donationId);
        assertThat(list.get(0).getTitle()).isEqualTo("Don masqué");
        assertThat(list.get(0).getMessage()).contains("Couscous").contains("automatiquement")
                .contains("Un administrateur va l'examiner");
        assertThat(list.get(1).getTitle()).isEqualTo("Don à examiner");
        assertThat(list.get(1).getMessage()).contains("Couscous").contains("Signalements");
        var push = ArgumentCaptor.forClass(NotificationPush.class);
        verify(pusher).pushToUser(eq(donor), push.capture());
        assertThat(push.getValue().donationTitle()).isEqualTo("Couscous");
        assertThat(push.getValue().donationId()).isEqualTo(donationId);
        verify(pusher).pushToUser(eq(admin), any(NotificationPush.class));
    }

    @Test
    void an_admin_decision_on_a_donation_tells_only_the_donor() {
        service.onDonationModerated(event("donation.moderated", new DonationModerated(donationId, "Couscous", donor,
                "HIDDEN", "ADMIN", List.of(admin)))); // même si adminIds est rempli : c'est un admin qui a décidé

        var list = saved();
        assertThat(list).extracting(Notification::getUserId).containsExactly(donor);
        assertThat(list.get(0).getMessage()).startsWith("Un administrateur a masqué");
    }

    @Test
    void a_restored_donation_tells_the_donor_it_is_visible_again() {
        service.onDonationModerated(event("donation.moderated", new DonationModerated(donationId, "Couscous", donor,
                "RESTORED", "ADMIN", List.of())));

        var list = saved();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getType()).isEqualTo("donation.restored");
        assertThat(list.get(0).getTitle()).isEqualTo("Don rétabli");
        assertThat(list.get(0).getMessage()).contains("de nouveau visible");
    }

    @Test
    void a_deleted_donation_tells_the_donor() {
        service.onDonationModerated(event("donation.moderated", new DonationModerated(donationId, "Couscous", donor,
                "DELETED", "ADMIN", null)));

        var list = saved();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getType()).isEqualTo("donation.deleted");
        assertThat(list.get(0).getTitle()).isEqualTo("Don supprimé");
    }

    @Test
    void an_unknown_moderation_action_is_rejected_so_it_goes_to_the_dead_letter_topic() {
        assertThatThrownBy(() -> service.onDonationModerated(event("donation.moderated",
                new DonationModerated(donationId, "Couscous", donor, "EXPLODED", "ADMIN", List.of()))))
                .isInstanceOf(IllegalArgumentException.class);

        verify(notifications, never()).saveAll(any());
    }

    @Test
    void an_accepted_report_thanks_the_reporter_without_a_link_to_the_donation() {
        service.onReportDecided(event("report.decided", new ReportDecided(UUID.randomUUID(), donationId, "Couscous",
                association, "ACCEPTED")));

        var notification = saved().get(0);
        assertThat(notification.getUserId()).isEqualTo(association);
        assertThat(notification.getType()).isEqualTo("report.accepted");
        assertThat(notification.getDonationId()).isNull(); // un don masqué n'est plus consultable par une association
        assertThat(notification.getTitle()).isEqualTo("Signalement retenu");
        assertThat(notification.getMessage()).contains("Merci").contains("Couscous").contains("retenu");
    }

    @Test
    void a_rejected_report_says_it_was_examined_but_not_retained() {
        service.onReportDecided(event("report.decided", new ReportDecided(UUID.randomUUID(), donationId, "Couscous",
                association, "REJECTED")));

        var notification = saved().get(0);
        assertThat(notification.getType()).isEqualTo("report.rejected");
        assertThat(notification.getTitle()).isEqualTo("Signalement examiné");
        assertThat(notification.getMessage()).contains("pas été retenu");
    }

    @Test
    void an_unknown_report_decision_is_rejected() {
        assertThatThrownBy(() -> service.onReportDecided(event("report.decided",
                new ReportDecided(UUID.randomUUID(), donationId, "Couscous", association, "MAYBE"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void the_same_moderation_event_delivered_twice_notifies_once() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        service.onDonationModerated(event("donation.moderated", new DonationModerated(donationId, "Couscous", donor,
                "RESTORED", "ADMIN", List.of())));

        verify(notifications, never()).saveAll(any());
    }

    @Test
    void a_new_badge_congratulates_its_owner_with_one_type_per_badge() {
        service.onBadgeEarned(event("badge.earned", new BadgeEarned(donor, "HERO", "Héros Anti-Gaspillage", 100)));

        var list = saved();
        assertThat(list).hasSize(1);
        var notification = list.get(0);
        assertThat(notification.getUserId()).isEqualTo(donor);
        assertThat(notification.getType()).isEqualTo("badge.hero");
        assertThat(notification.getTitle()).isEqualTo("Nouveau badge !");
        assertThat(notification.getMessage()).isEqualTo(
                "Bravo ! Vous avez débloqué le badge « Héros Anti-Gaspillage » : 100 kg collectés.");
        assertThat(notification.getDonationId()).isNull();
        verify(pusher).pushToUser(eq(donor), any(NotificationPush.class));
    }

    @Test
    void an_association_gets_its_badge_notification_too() {
        service.onBadgeEarned(event("badge.earned", new BadgeEarned(association, "AMBASSADOR", "Ambassadeur N3awen", 1000)));

        assertThat(saved().get(0).getType()).isEqualTo("badge.ambassador");
        assertThat(saved().get(0).getUserId()).isEqualTo(association);
    }

    @Test
    void a_badge_event_without_code_is_rejected_so_it_goes_to_the_dead_letter_topic() {
        assertThatThrownBy(() -> service.onBadgeEarned(event("badge.earned", new BadgeEarned(donor, " ", "x", 100))))
                .isInstanceOf(IllegalArgumentException.class);

        verify(notifications, never()).saveAll(any());
    }

    @Test
    void the_same_badge_event_delivered_twice_notifies_once() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        service.onBadgeEarned(event("badge.earned", new BadgeEarned(donor, "HERO", "Héros Anti-Gaspillage", 100)));

        verify(notifications, never()).saveAll(any());
    }
}
