package ma.n3awen.notification.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.UUID;
import ma.n3awen.notification.event.AdminEvents.AdminAlert;
import ma.n3awen.notification.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.GamificationEvents.BadgeEarned;
import ma.n3awen.notification.event.ModerationEvents.DonationModerated;
import ma.n3awen.notification.event.ModerationEvents.ReportDecided;
import ma.n3awen.notification.event.ReservationEvents.DisputeResolved;
import ma.n3awen.notification.event.ReservationEvents.ReservationDisputed;
import ma.n3awen.notification.service.AccountNotificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class AccountEventsConsumerTest {

    private final AccountNotificationService service = mock(AccountNotificationService.class);
    private final AccountEventsConsumer consumer = new AccountEventsConsumer(JsonMapper.builder().build(), service);

    private static String envelope(int version, String type, String data) {
        return """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a22","type":"%s","version":%d,
                 "occurredAt":"2026-12-06T10:00:00Z","traceId":null,"champDuFutur":1,"data":%s}
                """.formatted(type, version, data);
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_blocked_event_is_read_and_given_to_the_service() {
        consumer.onBlocked(envelope(1, "association.blocked", """
                {"associationId":"00000000-0000-0000-0000-000000000201",
                 "blockedUntil":"2026-12-07T10:00:00Z","penaltyPoints":20,"nouveau":"x"}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onBlocked(captor.capture());
        var data = ((EventEnvelope<AssociationBlocked>) captor.getValue()).data();
        assertThat(data.associationId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000201"));
        assertThat(data.blockedUntil()).isEqualTo(Instant.parse("2026-12-07T10:00:00Z"));
        assertThat(data.penaltyPoints()).isEqualTo(20);
    }

    @Test
    @SuppressWarnings("unchecked")
    void an_admin_alert_is_read_with_its_recipients() {
        consumer.onAdminAlert(envelope(1, "admin.alert", """
                {"kind":"REPEATED_BLOCKS","associationId":"00000000-0000-0000-0000-000000000201",
                 "associationName":"Al Amal","blocks":3,"windowDays":90,
                 "recipientIds":["00000000-0000-0000-0000-000000000001"]}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onAdminAlert(captor.capture());
        var data = ((EventEnvelope<AdminAlert>) captor.getValue()).data();
        assertThat(data.kind()).isEqualTo("REPEATED_BLOCKS");
        assertThat(data.blocks()).isEqualTo(3);
        assertThat(data.recipientIds()).containsExactly(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    }

    @Test
    void an_event_in_an_unsupported_version_is_ignored() {
        consumer.onBlocked(envelope(2, "association.blocked",
                "{\"associationId\":\"00000000-0000-0000-0000-000000000201\",\"blockedUntil\":null,\"penaltyPoints\":20}"));

        verify(service, never()).onBlocked(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_dispute_is_read_and_given_to_the_service() {
        consumer.onDisputed(envelope(1, "reservation.disputed", """
                {"reservationId":"00000000-0000-0000-0000-000000000301",
                 "donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "donorId":"00000000-0000-0000-0000-000000000102",
                 "associationId":"00000000-0000-0000-0000-000000000201","associationName":"Al Amal","nouveau":1}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onDisputed(captor.capture());
        var data = ((EventEnvelope<ReservationDisputed>) captor.getValue()).data();
        assertThat(data.donationTitle()).isEqualTo("Couscous");
        assertThat(data.donorId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000102"));
        assertThat(data.associationName()).isEqualTo("Al Amal");
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_dispute_resolution_is_read_and_given_to_the_service() {
        consumer.onDisputeResolved(envelope(1, "reservation.dispute_resolved", """
                {"reservationId":"00000000-0000-0000-0000-000000000301",
                 "donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "donorId":"00000000-0000-0000-0000-000000000102",
                 "associationId":"00000000-0000-0000-0000-000000000201",
                 "outcome":"ACCEPTED","decidedBy":"ADMIN","penaltyCancelled":true}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onDisputeResolved(captor.capture());
        var data = ((EventEnvelope<DisputeResolved>) captor.getValue()).data();
        assertThat(data.outcome()).isEqualTo("ACCEPTED");
        assertThat(data.decidedBy()).isEqualTo("ADMIN");
        assertThat(data.penaltyCancelled()).isTrue();
    }

    @Test
    void a_dispute_in_an_unsupported_version_is_ignored() {
        consumer.onDisputed(envelope(2, "reservation.disputed", """
                {"reservationId":"00000000-0000-0000-0000-000000000301",
                 "donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "donorId":"00000000-0000-0000-0000-000000000102",
                 "associationId":"00000000-0000-0000-0000-000000000201","associationName":"Al Amal"}"""));
        consumer.onDisputeResolved(envelope(2, "reservation.dispute_resolved", """
                {"reservationId":"00000000-0000-0000-0000-000000000301",
                 "donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "donorId":"00000000-0000-0000-0000-000000000102",
                 "associationId":"00000000-0000-0000-0000-000000000201",
                 "outcome":"ACCEPTED","decidedBy":"DONOR","penaltyCancelled":false}"""));

        verify(service, never()).onDisputed(any());
        verify(service, never()).onDisputeResolved(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_moderated_donation_is_read_with_the_admins_to_alert() {
        consumer.onDonationModerated(envelope(1, "donation.moderated", """
                {"donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "donorId":"00000000-0000-0000-0000-000000000102","action":"HIDDEN","decidedBy":"SYSTEM",
                 "adminIds":["00000000-0000-0000-0000-000000000001"],"nouveau":1}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onDonationModerated(captor.capture());
        var data = ((EventEnvelope<DonationModerated>) captor.getValue()).data();
        assertThat(data.action()).isEqualTo("HIDDEN");
        assertThat(data.decidedBy()).isEqualTo("SYSTEM");
        assertThat(data.adminIds()).containsExactly(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_report_decision_is_read_and_given_to_the_service() {
        consumer.onReportDecided(envelope(1, "report.decided", """
                {"reportId":"00000000-0000-0000-0000-000000007001",
                 "donationId":"00000000-0000-0000-0000-000000001001","donationTitle":"Couscous",
                 "reporterId":"00000000-0000-0000-0000-000000000201","decision":"REJECTED"}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onReportDecided(captor.capture());
        var data = ((EventEnvelope<ReportDecided>) captor.getValue()).data();
        assertThat(data.decision()).isEqualTo("REJECTED");
        assertThat(data.reporterId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000201"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_badge_event_is_read_and_given_to_the_service() {
        consumer.onBadgeEarned(envelope(1, "badge.earned", """
                {"userId":"00000000-0000-0000-0000-000000000102","badgeCode":"HERO",
                 "badgeName":"Héros Anti-Gaspillage","thresholdKg":100,"nouveau":1}"""));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onBadgeEarned(captor.capture());
        var data = ((EventEnvelope<BadgeEarned>) captor.getValue()).data();
        assertThat(data.badgeCode()).isEqualTo("HERO");
        assertThat(data.thresholdKg()).isEqualTo(100);
    }

    @Test
    void moderation_events_in_an_unsupported_version_are_ignored() {
        consumer.onDonationModerated(envelope(2, "donation.moderated", "{}"));
        consumer.onReportDecided(envelope(2, "report.decided", "{}"));
        consumer.onBadgeEarned(envelope(2, "badge.earned", "{}"));

        verify(service, never()).onDonationModerated(any());
        verify(service, never()).onReportDecided(any());
        verify(service, never()).onBadgeEarned(any());
    }
}
