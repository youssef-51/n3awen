package ma.n3awen.core.shared.outbox;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lecture et marquage des événements de la table outbox_events (écriture : OutboxService). */
@Repository
@RequiredArgsConstructor
public class OutboxRepository {

    private final JdbcClient jdbc;
    private final Clock clock;

    /** Les plus anciens d'abord, pour garder l'ordre de création (index partiel idx_outbox_unpublished). */
    public List<OutboxMessage> findUnpublished(int limit) {
        return jdbc.sql("""
                SELECT id, aggregate_id, topic, CAST(payload AS text) AS payload
                FROM outbox_events
                WHERE published_at IS NULL
                ORDER BY created_at, id
                LIMIT :limit
                """)
                .param("limit", limit)
                .query((rs, rowNum) -> new OutboxMessage(
                        rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        rs.getString("topic"),
                        rs.getString("payload")))
                .list();
    }

    /** Événements écrits mais pas encore publiés sur Kafka (métrique n3awen.outbox.pending). */
    public long countUnpublished() {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL")
                .query(Long.class)
                .single();
    }

    public void markPublished(UUID id) {
        jdbc.sql("UPDATE outbox_events SET published_at = :now WHERE id = :id")
                .param("now", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .param("id", id)
                .update();
    }
}
