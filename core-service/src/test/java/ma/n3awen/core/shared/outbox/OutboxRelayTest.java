package ma.n3awen.core.shared.outbox;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

@SuppressWarnings("unchecked")
class OutboxRelayTest {

    private final OutboxRepository repository = mock(OutboxRepository.class);
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final OutboxRelay relay = new OutboxRelay(repository, kafka);

    private final OutboxMessage first = new OutboxMessage(UUID.randomUUID(), UUID.randomUUID(), "donation.created", "{\"n\":1}");
    private final OutboxMessage second = new OutboxMessage(UUID.randomUUID(), UUID.randomUUID(), "donation.reserved", "{\"n\":2}");

    @Test
    void publishes_in_order_with_donation_id_as_key_then_marks_published() {
        when(repository.findUnpublished(OutboxRelay.BATCH_SIZE)).thenReturn(List.of(first, second));
        when(kafka.send(any(String.class), any(String.class), any(String.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        relay.relay();

        InOrder order = inOrder(kafka, repository);
        order.verify(kafka).send("donation.created", first.aggregateId().toString(), "{\"n\":1}");
        order.verify(repository).markPublished(first.id());
        order.verify(kafka).send("donation.reserved", second.aggregateId().toString(), "{\"n\":2}");
        order.verify(repository).markPublished(second.id());
    }

    @Test
    void keeps_events_and_stops_when_kafka_is_down() {
        when(repository.findUnpublished(OutboxRelay.BATCH_SIZE)).thenReturn(List.of(first, second));
        when(kafka.send(eq("donation.created"), any(String.class), any(String.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        relay.relay();

        verify(repository, never()).markPublished(any());
        verify(kafka, never()).send(eq("donation.reserved"), any(String.class), any(String.class));
    }

    @Test
    void does_nothing_when_outbox_is_empty() {
        when(repository.findUnpublished(OutboxRelay.BATCH_SIZE)).thenReturn(List.of());

        relay.relay();

        verify(kafka, never()).send(any(String.class), any(String.class), any(String.class));
    }
}
