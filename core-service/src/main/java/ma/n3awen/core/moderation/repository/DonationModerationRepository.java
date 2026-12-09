package ma.n3awen.core.moderation.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.DonationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Masquer, rétablir ou supprimer un don à la main (US-28), en SQL natif. */
@Repository
@RequiredArgsConstructor
public class DonationModerationRepository {

    /** Ce qu'il faut pour décider, et pour republier le pin d'un don rétabli. */
    public record ModeratedDonation(UUID donorId, DonationStatus status, String title, String type, BigDecimal weightKg,
                                    Instant expireAt, double lat, double lng) {
    }

    private final JdbcClient jdbc;

    public Optional<ModeratedDonation> lock(UUID donationId) {
        return jdbc.sql("""
                SELECT donor_id, status, title, type, weight_kg, expire_at,
                       public.ST_Y(CAST(location AS public.geometry)) AS lat,
                       public.ST_X(CAST(location AS public.geometry)) AS lng
                FROM donations WHERE id = :id FOR UPDATE
                """)
                .param("id", donationId)
                .query((rs, i) -> new ModeratedDonation(
                        rs.getObject("donor_id", UUID.class),
                        DonationStatus.valueOf(rs.getString("status")),
                        rs.getString("title"),
                        rs.getString("type"),
                        rs.getBigDecimal("weight_kg"),
                        rs.getObject("expire_at", OffsetDateTime.class).toInstant(),
                        rs.getDouble("lat"),
                        rs.getDouble("lng")))
                .optional();
    }

    public void setStatus(UUID donationId, DonationStatus status, Instant now) {
        jdbc.sql("UPDATE donations SET status = :status, version = version + 1, updated_at = :now WHERE id = :id")
                .param("id", donationId)
                .param("status", status.name())
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
    }
}
