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

/** Accès SQL aux réservations (requêtes natives, comme les autres modules de lecture/écriture ciblée). */
@Repository
@RequiredArgsConstructor
public class ReservationRepository {

    /** Ligne de la table reservations (sans le hash du code, qui ne sort jamais de la base). */
    public record Row(
            UUID id,
            UUID donationId,
            UUID associationId,
            ReservationStatus status,
            Instant reservedAt,
            Instant expiresAt) {
    }

    private static final String COLUMNS = "id, donation_id, association_id, status, reserved_at, expires_at";

    private final JdbcClient jdbc;

    /**
     * Verrouille la ligne de l'association jusqu'à la fin de la transaction : ses réservations sont traitées
     * l'une après l'autre, donc la limite de 3 réservations actives ne peut pas être dépassée par deux clics
     * simultanés sur deux dons différents.
     */
    public void lockAssociation(UUID associationId) {
        jdbc.sql("SELECT id FROM users WHERE id = :id FOR UPDATE")
                .param("id", associationId)
                .query((rs, rowNum) -> rs.getObject("id", UUID.class))
                .optional();
    }

    public Optional<Row> findByIdempotencyKey(UUID idempotencyKey) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM reservations WHERE idempotency_key = :key")
                .param("key", idempotencyKey)
                .query((rs, rowNum) -> toRow(rs))
                .optional();
    }

    public Optional<Row> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM reservations WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> toRow(rs))
                .optional();
    }

    /** Réservations ACTIVE dont le délai n'est pas écoulé (le job de libération, N3W-24, nettoie les autres). */
    public long countActive(UUID associationId, Instant now) {
        return jdbc.sql("""
                SELECT count(*) FROM reservations
                WHERE association_id = :association AND status = 'ACTIVE' AND expires_at > :now
                """)
                .param("association", associationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> rs.getLong(1))
                .single();
    }

    public void insert(UUID id, UUID donationId, UUID associationId, UUID idempotencyKey, String pickupCodeHash,
                       Instant reservedAt, Instant expiresAt) {
        jdbc.sql("""
                INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status,
                                          pickup_code_hash, failed_attempts, reserved_at, expires_at)
                VALUES (:id, :donationId, :associationId, :key, 'ACTIVE', :hash, 0, :reservedAt, :expiresAt)
                """)
                .param("id", id)
                .param("donationId", donationId)
                .param("associationId", associationId)
                .param("key", idempotencyKey)
                .param("hash", pickupCodeHash)
                .param("reservedAt", OffsetDateTime.ofInstant(reservedAt, ZoneOffset.UTC))
                .param("expiresAt", OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC))
                .update();
    }

    private static Row toRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(
                rs.getObject("id", UUID.class),
                rs.getObject("donation_id", UUID.class),
                rs.getObject("association_id", UUID.class),
                ReservationStatus.valueOf(rs.getString("status")),
                rs.getObject("reserved_at", OffsetDateTime.class).toInstant(),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant());
    }
}
