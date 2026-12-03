package ma.n3awen.core.shared.outbox;

import java.util.UUID;

/** Une ligne non publiée de outbox_events. */
public record OutboxMessage(UUID id, UUID aggregateId, String topic, String payload) {
}
