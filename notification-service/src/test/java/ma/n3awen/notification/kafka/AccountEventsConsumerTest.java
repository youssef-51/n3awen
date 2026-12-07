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
}
