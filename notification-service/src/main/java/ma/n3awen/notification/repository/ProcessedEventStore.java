package ma.n3awen.notification.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Idempotence : un événement Kafka (eventId) n'est traité qu'une fois, même s'il est livré deux fois. */
@Repository
@RequiredArgsConstructor
public class ProcessedEventStore {

    private final JdbcClient jdbc;

    /**
     * Enregistre l'événement comme traité. À appeler dans la transaction qui écrit les notifications : si elle
     * est annulée, l'événement n'est pas marqué et sera retraité.
     *
     * @return true si l'événement est nouveau, false s'il avait déjà été traité (doublon à ignorer)
     */
    public boolean markProcessed(UUID eventId) {
        return jdbc.sql("INSERT INTO processed_events (event_id) VALUES (:id) ON CONFLICT (event_id) DO NOTHING")
                .param("id", eventId)
                .update() == 1;
    }
}
