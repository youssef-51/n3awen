package ma.n3awen.core.shared.audit;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Journal des actions d'administration (table admin_actions) : qui, quand, quoi, pourquoi. */
@Component
@RequiredArgsConstructor
public class AdminActionLog {

    private final JdbcClient jdbc;
    private final Clock clock;

    public void record(UUID adminId, String action, String targetType, UUID targetId, String reason) {
        jdbc.sql("""
                INSERT INTO admin_actions (id, admin_id, action, target_type, target_id, reason, created_at)
                VALUES (:id, :adminId, :action, :targetType, :targetId, :reason, :createdAt)
                """)
                .param("id", UUID.randomUUID())
                .param("adminId", adminId)
                .param("action", action)
                .param("targetType", targetType)
                .param("targetId", targetId)
                .param("reason", reason)
                .param("createdAt", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .update();
    }
}
