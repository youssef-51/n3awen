package ma.n3awen.core.shared.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Enveloppe commune à tous les événements Kafka.
 * La clé Kafka est toujours l'identifiant du don (ou de l'association) concerné.
 *
 * @param eventId    identifiant unique, utilisé pour l'idempotence côté consommateur
 * @param type       nom du topic (ex. "donation.reserved")
 * @param version    version du schéma de data (incrémentée si un champ est supprimé ou renommé)
 * @param occurredAt date de l'événement (UTC)
 * @param traceId    identifiant de trace propagé entre services
 * @param data       contenu métier de l'événement
 */
public record EventEnvelope<T>(
        UUID eventId,
        String type,
        int version,
        Instant occurredAt,
        String traceId,
        T data) {

    public static <T> EventEnvelope<T> of(String type, T data, String traceId) {
        return new EventEnvelope<>(UUID.randomUUID(), type, 1, Instant.now(), traceId, data);
    }
}
