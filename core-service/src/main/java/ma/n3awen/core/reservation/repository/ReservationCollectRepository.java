package ma.n3awen.core.reservation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.model.ReservationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Accès SQL de la confirmation de collecte (US-18). */
@Repository
@RequiredArgsConstructor
public class ReservationCollectRepository {

    /** Réservation à collecter, avec le donateur du don et le hash du code. */
    public record Target(
            UUID id,
            UUID donationId,
            UUID associationId,
            UUID donorId,
            ReservationStatus status,
            Instant expiresAt,
            String pickupCodeHash,
            int failedAttempts,
            Instant lockedUntil) {
    }

    private final JdbcClient jdbc;

    /**
     * Lit la réservation en la verrouillant jusqu'à la fin de la transaction : deux saisies simultanées sont
     * traitées l'une après l'autre (le compteur d'essais ne se perd pas) et le job de libération (SKIP LOCKED)
     * ne la libère pas en pleine validation.
     */
    public Optional<Target> findForCollect(UUID reservationId) {
        return jdbc.sql(SELECT_TARGET + " WHERE r.id = :id FOR UPDATE OF r")
                .param("id", reservationId)
                .query((rs, rowNum) -> toTarget(rs))
                .optional();
    }

    /**
     * Même lecture sans verrou, pour afficher le QR (N3W-25) : une lecture seule ne doit ni attendre une validation
     * en cours ni la bloquer, et FOR UPDATE est interdit dans une transaction en lecture seule.
     */
    public Optional<Target> findForQr(UUID reservationId) {
        return jdbc.sql(SELECT_TARGET + " WHERE r.id = :id")
                .param("id", reservationId)
                .query((rs, rowNum) -> toTarget(rs))
                .optional();
    }

    private static final String SELECT_TARGET = """
            SELECT r.id, r.donation_id, r.association_id, d.donor_id, r.status, r.expires_at,
                   r.pickup_code_hash, r.failed_attempts, r.collect_locked_until
            FROM reservations r
            JOIN donations d ON d.id = r.donation_id
            """;

    private static Target toTarget(java.sql.ResultSet rs) throws java.sql.SQLException {
        OffsetDateTime lockedUntil = rs.getObject("collect_locked_until", OffsetDateTime.class);
        return new Target(
                rs.getObject("id", UUID.class),
                rs.getObject("donation_id", UUID.class),
                rs.getObject("association_id", UUID.class),
                rs.getObject("donor_id", UUID.class),
                ReservationStatus.valueOf(rs.getString("status")),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                rs.getString("pickup_code_hash"),
                rs.getInt("failed_attempts"),
                lockedUntil == null ? null : lockedUntil.toInstant());
    }

    /** Enregistre un code faux : nouveau nombre d'essais et fin du blocage (null si pas bloqué). */
    public void recordFailedAttempt(UUID reservationId, int failedAttempts, Instant lockedUntil) {
        jdbc.sql("""
                UPDATE reservations SET failed_attempts = :attempts, collect_locked_until = :lockedUntil
                WHERE id = :id
                """)
                .param("id", reservationId)
                .param("attempts", failedAttempts)
                .param("lockedUntil", lockedUntil == null ? null : OffsetDateTime.ofInstant(lockedUntil, ZoneOffset.UTC))
                .update();
    }

    /** Réservation ACTIVE et non expirée -> COLLECTED. @return false si elle n'était plus dans cet état. */
    public boolean markCollected(UUID reservationId, Instant now) {
        return jdbc.sql("""
                UPDATE reservations
                SET status = 'COLLECTED', collected_at = :now, failed_attempts = 0, collect_locked_until = NULL
                WHERE id = :id AND status = 'ACTIVE' AND expires_at > :now
                """)
                .param("id", reservationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }
}
