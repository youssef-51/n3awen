package ma.n3awen.core.shared.retention;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL de la rétention des données (loi 09-08, minimisation) : événements outbox publiés et justificatifs refusés. */
@Repository
@RequiredArgsConstructor
public class RetentionRepository {

    /** Justificatif d'une association refusée, à supprimer du stockage. */
    public record RejectedDocument(UUID associationId, String documentKey) {
    }

    private final JdbcClient jdbc;

    /** Supprime les événements outbox publiés avant cette date. Les non publiés ne sont jamais touchés. */
    public int deletePublishedOutboxBefore(Instant limit) {
        return jdbc.sql("DELETE FROM outbox_events WHERE published_at IS NOT NULL AND published_at < :limit")
                .param("limit", OffsetDateTime.ofInstant(limit, ZoneOffset.UTC))
                .update();
    }

    /** Associations refusées avant cette date dont le justificatif est encore conservé (les plus anciennes d'abord). */
    public List<RejectedDocument> findRejectedDocumentsBefore(Instant limit, int max) {
        return jdbc.sql("""
                SELECT user_id, document_key
                FROM association_profiles
                WHERE verification_status = 'REJECTED' AND document_key IS NOT NULL AND reviewed_at < :limit
                ORDER BY reviewed_at
                LIMIT :max
                """)
                .param("limit", OffsetDateTime.ofInstant(limit, ZoneOffset.UTC))
                .param("max", max)
                .query((rs, rowNum) -> new RejectedDocument(rs.getObject("user_id", UUID.class),
                        rs.getString("document_key")))
                .list();
    }

    /** Oublie la clé du justificatif, une fois le fichier supprimé. Sans effet si la clé a changé entre-temps. */
    public boolean clearDocumentKey(UUID associationId, String documentKey) {
        return jdbc.sql("UPDATE association_profiles SET document_key = NULL "
                        + "WHERE user_id = :id AND document_key = :key AND verification_status = 'REJECTED'")
                .param("id", associationId)
                .param("key", documentKey)
                .update() == 1;
    }
}
