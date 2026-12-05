package ma.n3awen.core.donation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Passage en EXPIRED des dons dont l'heure limite est dépassée (US-13). */
@Repository
@RequiredArgsConstructor
public class DonationExpirationRepository {

    /** Don qui vient d'expirer. */
    public record Expired(UUID donationId, UUID donorId) {
    }

    private final JdbcClient jdbc;

    /**
     * Fait expirer au plus {@code limit} dons AVAILABLE dont expire_at est <= now, en un seul UPDATE.
     * Seuls les dons AVAILABLE sont touchés : un don RESERVED garde sa réservation jusqu'à son expiresAt.
     * FOR UPDATE SKIP LOCKED : on ne bloque jamais une réservation en cours et deux instances ne se marchent
     * pas dessus ; si une réservation gagne la course, le don n'est plus AVAILABLE et n'est pas expiré.
     */
    public List<Expired> expireOverdue(Instant now, int limit) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'EXPIRED', version = version + 1, updated_at = :now
                WHERE id IN (
                    SELECT id FROM donations
                    WHERE status = 'AVAILABLE' AND expire_at <= :now
                    ORDER BY expire_at
                    LIMIT :limit
                    FOR UPDATE SKIP LOCKED)
                RETURNING id, donor_id
                """)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .param("limit", limit)
                .query((rs, rowNum) -> new Expired(rs.getObject("id", UUID.class), rs.getObject("donor_id", UUID.class)))
                .list();
    }
}
