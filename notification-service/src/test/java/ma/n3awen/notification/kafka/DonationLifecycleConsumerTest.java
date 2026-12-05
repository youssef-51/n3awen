package ma.n3awen.notification.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import ma.n3awen.notification.event.DonationEvents.DonationExpired;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.service.LifecycleNotificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class DonationLifecycleConsumerTest {

    private final LifecycleNotificationService service = mock(LifecycleNotificationService.class);
    private final DonationLifecycleConsumer consumer =
            new DonationLifecycleConsumer(JsonMapper.builder().build(), service);

    private static String envelope(int version, String type, String data) {
        return """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a22","type":"%s","version":%d,
                 "occurredAt":"2026-12-14T10:15:30Z","traceId":null,"champDuFutur":1,"data":%s}
                """.formatted(type, version, data);
    }

    @Test
    @SuppressWarnings("unchecked")
    void a_reserved_event_is_read_and_given_to_the_service_even_with_an_unknown_field() {
        String data = """
                {"donationId":"00000000-0000-0000-0000-000000001001",
                 "reservationId":"5d1c2b3a-0000-4000-8000-000000000001",
                 "donorId":"00000000-0000-0000-0000-000000000102",
                 "associationId":"00000000-0000-0000-0000-000000000201",
                 "expiresAt":"2026-12-14T10:30:30Z","nouveau":"x"}""";

        consumer.onReserved(envelope(1, "donation.reserved", data));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onReserved(captor.capture());
        var event = (EventEnvelope<DonationReserved>) captor.getValue();
        assertThat(event.data().donorId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000000102"));
        assertThat(event.data().expiresAt()).isNotNull();
    }

    @Test
    void an_event_in_an_unsupported_version_is_ignored() {
        consumer.onExpired(envelope(2, "donation.expired",
                "{\"donationId\":\"00000000-0000-0000-0000-000000001001\",\"donorId\":null}"));

        verify(service, never()).onExpired(any());
    }

    @Test
    void an_unreadable_message_fails_so_that_it_goes_to_the_dead_letter_topic() {
        assertThatThrownBy(() -> consumer.onCollected("pas du JSON")).isInstanceOf(JacksonException.class);

        verify(service, never()).onCollected(any());
    }

    @Test
    void each_topic_is_routed_to_its_own_handler() {
        consumer.onExpired(envelope(1, "donation.expired",
                "{\"donationId\":\"00000000-0000-0000-0000-000000001001\",\"donorId\":\"00000000-0000-0000-0000-000000000102\"}"));

        var captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(service).onExpired(captor.capture());
        assertThat(captor.getValue().data()).isInstanceOf(DonationExpired.class);
    }
}
