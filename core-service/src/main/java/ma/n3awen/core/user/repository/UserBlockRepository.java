package ma.n3awen.core.user.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Blocage temporaire des réservations d'une association (users.blocked_until) et comptes administrateurs. */
@Repository
@RequiredArgsConstructor
public class UserBlockRepository {

    /** Association actuellement bloquée. */
    public record Blocked(UUID id, String name, Instant blockedUntil) {
    }

    private final JdbcClient jdbc;

    /** Bloque les réservations jusqu'à {@code until}. @return false si le compte n'existe pas. */
    public boolean block(UUID userId, Instant until, Instant now) {
        return jdbc.sql("UPDATE users SET blocked_until = :until, updated_at = :now WHERE id = :id")
                .param("id", userId)
                .param("until", utc(until))
                .param("now", utc(now))
                .update() == 1;
    }

    /** Lève un blocage encore en cours. @return false si l'association n'était pas bloquée à cet instant. */
    public boolean unblock(UUID associationId, Instant now) {
        return jdbc.sql("""
                UPDATE users SET blocked_until = NULL, updated_at = :now
                WHERE id = :id AND type = 'ASSOCIATION' AND blocked_until IS NOT NULL AND blocked_until > :now
                """)
                .param("id", associationId)
                .param("now", utc(now))
                .update() == 1;
    }

    public boolean isAssociation(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM users WHERE id = :id AND type = 'ASSOCIATION'")
                .param("id", userId)
                .query((rs, i) -> rs.getInt(1))
                .single() == 1;
    }

    public Optional<String> nameOf(UUID userId) {
        return jdbc.sql("SELECT name FROM users WHERE id = :id")
                .param("id", userId)
                .query((rs, i) -> rs.getString(1))
                .optional();
    }

    /** Associations dont le blocage n'est pas terminé, la fin la plus lointaine d'abord. */
    public List<Blocked> listBlocked(Instant now) {
        return jdbc.sql("""
                SELECT id, name, blocked_until FROM users
                WHERE type = 'ASSOCIATION' AND blocked_until > :now
                ORDER BY blocked_until DESC
                """)
                .param("now", utc(now))
                .query((rs, i) -> new Blocked(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getObject("blocked_until", OffsetDateTime.class).toInstant()))
                .list();
    }

    public List<UUID> activeAdminIds() {
        return jdbc.sql("SELECT id FROM users WHERE type = 'ADMIN' AND status = 'ACTIVE' ORDER BY created_at")
                .query((rs, i) -> rs.getObject("id", UUID.class))
                .list();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
