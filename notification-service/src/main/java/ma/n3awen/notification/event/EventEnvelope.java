package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;

/**
 * COPIE CÔTÉ CONSOMMATEUR de l'enveloppe des événements (contrat : docs/events/).
 * Lecture typique (Jackson 3, package tools.jackson.databind) :
 *   JavaType t = jsonMapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationReserved.class);
 *   EventEnvelope<DonationReserved> e = jsonMapper.readValue(json, t);
 * Avant traitement : vérifier eventId dans processed_events (idempotence) et la version supportée.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope<T>(
        UUID eventId,
        String type,
        int version,
        Instant occurredAt,
        String traceId,
        T data) {
}
