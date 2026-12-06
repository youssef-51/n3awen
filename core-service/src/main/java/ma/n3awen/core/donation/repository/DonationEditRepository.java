package ma.n3awen.core.donation.repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Modification et annulation d'un don par son donateur (US-12). Chaque changement est une seule instruction
 * conditionnelle (ADR-005) : « ce donateur, statut AVAILABLE, heure limite non dépassée ». Si un association réserve
 * au même instant, une seule des deux instructions modifie la ligne ; l'autre en modifie 0.
 */
@Repository
@RequiredArgsConstructor
public class DonationEditRepository {

    private final JdbcClient jdbc;

    /** Propriétaire et statut d'un don, pour expliquer pourquoi une modification n'a rien changé. */
    public record OwnerAndStatus(UUID donorId, String status) {
    }

    /**
     * Met à jour le don. Les champs facultatifs à null restent inchangés (COALESCE).
     *
     * @return le don modifié, vide si le don n'existe pas, n'est pas à ce donateur, n'est plus AVAILABLE ou a expiré
     */
    public Optional<DonationResponse> update(UUID donationId, UUID donorId, String title, int quantity,
                                             Instant expireAt, String type, BigDecimal weightKg, String description,
                                             String storage, String allergens, String photoKey, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET title = :title, quantity = :quantity, expire_at = :expireAt,
                    type = COALESCE(:type, type),
                    weight_kg = COALESCE(:weightKg, weight_kg),
                    description = COALESCE(:description, description),
                    storage = COALESCE(:storage, storage),
                    allergens = COALESCE(CAST(:allergens AS varchar(50)[]), allergens),
                    photo_key = COALESCE(:photoKey, photo_key),
                    version = version + 1, updated_at = :now
                WHERE id = :id AND donor_id = :donorId AND status = 'AVAILABLE' AND expire_at > :now
                RETURNING id, title, type, quantity, weight_kg, expire_at, status, created_at
                """)
                .param("id", donationId)
                .param("donorId", donorId)
                .param("title", title)
                .param("quantity", quantity)
                .param("expireAt", utc(expireAt))
                .param("type", type, Types.VARCHAR)
                .param("weightKg", weightKg, Types.NUMERIC)
                .param("description", description, Types.VARCHAR)
                .param("storage", storage, Types.VARCHAR)
                .param("allergens", allergens, Types.VARCHAR)
                .param("photoKey", photoKey, Types.VARCHAR)
                .param("now", utc(now))
                .query((rs, rowNum) -> new DonationResponse(
                        rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("type"),
                        rs.getInt("quantity"), rs.getBigDecimal("weight_kg"),
                        rs.getObject("expire_at", OffsetDateTime.class).toInstant(), rs.getString("status"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .optional();
    }

    /** AVAILABLE -> CANCELLED pour ce donateur, atomiquement. @return false si rien n'a changé. */
    public boolean cancel(UUID donationId, UUID donorId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'CANCELLED', version = version + 1, updated_at = :now
                WHERE id = :id AND donor_id = :donorId AND status = 'AVAILABLE' AND expire_at > :now
                """)
                .param("id", donationId)
                .param("donorId", donorId)
                .param("now", utc(now))
                .update() == 1;
    }

    public Optional<OwnerAndStatus> findOwnerAndStatus(UUID donationId) {
        return jdbc.sql("SELECT donor_id, status FROM donations WHERE id = :id")
                .param("id", donationId)
                .query((rs, rowNum) -> new OwnerAndStatus(
                        rs.getObject("donor_id", UUID.class), rs.getString("status")))
                .optional();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
