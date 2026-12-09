package ma.n3awen.notification.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import ma.n3awen.notification.event.DonationEvents.DonationWidened;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.service.DonationNotificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class DonationWidenedConsumerTest {

    private final DonationNotificationService service = mock(DonationNotificationService.class);
    private final DonationWidenedConsumer consumer = new DonationWidenedConsumer(JsonMapper.builder().build(), service);

    private static String envelope(int version) {
        return """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a22","type":"donation.widened","version":%d,
                 "occurredAt":"2026-12-14T10:25:30Z","traceId":null,"champDuFutur":1,
                 "data":{"donationId":"00000000-0000-0000-0000-000000001001","radiusKm":10,
                         "recipientIds":["00000000-0000-0000-0000-000000000203"],
                         "title":"Couscous","type":"PLAT","weightKg":10.0,"expireAt":"2026-12-14T13:15:30Z",
                         "lat":31.6258,"lng":-7.9891,
                         "recipients":[{"associationId":"00000000-0000-0000-0000-000000000203","distanceM":6200}],
                         "nouveau":"x"}}
                """.formatted(version);
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_widened_event_is_read_and_given_to_the_service_even_with_unknown_fields() throws Exception {
        consumer.onMessage(envelope(1));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onDonationWidened(captor.capture());
        var data = ((EventEnvelope<DonationWidened>) captor.getValue()).data();
        assertThat(data.donationId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000001001"));
        assertThat(data.radiusKm()).isEqualTo(10);
        assertThat(data.recipients()).hasSize(1);
        assertThat(data.recipients().get(0).distanceM()).isEqualTo(6200);
    }

    @Test
    void an_event_in_an_unsupported_version_is_ignored() throws Exception {
        consumer.onMessage(envelope(2));

        verify(service, never()).onDonationWidened(any());
    }
}
