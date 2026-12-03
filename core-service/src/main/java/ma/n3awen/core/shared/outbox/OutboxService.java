package ma.n3awen.core.shared.outbox;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.event.EventEnvelope;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Pattern outbox : l'événement est écrit dans la MÊME transaction que la donnée métier.
 * Le relais vers Kafka (OutboxRelay, ticket N3W-52) lit ensuite les lignes non publiées.
 */
@Service
@RequiredArgsConstructor
public class OutboxService {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /** MANDATORY : refuse de s'exécuter hors transaction, pour ne jamais perdre l'atomicité. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String topic, UUID aggregateId, Object data) {
        EventEnvelope<Object> envelope = EventEnvelope.of(topic, data, MDC.get("traceId"));
        String json = objectMapper.writeValueAsString(envelope);
        jdbc.sql("""
                INSERT INTO outbox_events (id, aggregate_id, topic, payload, created_at)
                VALUES (:id, :aggregateId, :topic, CAST(:payload AS jsonb), :createdAt)
                """)
                .param("id", envelope.eventId())
                .param("aggregateId", aggregateId)
                .param("topic", topic)
                .param("payload", json)
                .param("createdAt", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .update();
    }
}
