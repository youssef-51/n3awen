package ma.n3awen.core.donation.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Passage du rayon de diffusion d'un don de 5 à 10 km, une seule fois par don (US-24, CDC 6.5). */
@Repository
@RequiredArgsConstructor
public class DonationWideningRepository {

    /** Don dont le rayon vient d'être élargi, avec son rayon d'avant et sa position. */
    public record Widened(
            UUID donationId,
            String title,
            String type,
            BigDecimal weightKg,
            Instant expireAt,
            double lat,
            double lng,
            int previousRadiusKm) {
    }

    private final JdbcClient jdbc;

    /**
     * Élargit à {@code widenedRadiusKm} au plus {@code limit} dons encore AVAILABLE, publiés depuis au moins
     * {@code createdBefore}, non expirés, dont le rayon est plus petit : la condition « radius_km plus petit » est ce
     * qui garantit l'élargissement une seule fois (un don déjà élargi n'est plus candidat).
     * Un don RESERVED n'est pas touché ; s'il est libéré plus tard il redevient candidat.
     * FOR UPDATE SKIP LOCKED : on ne bloque jamais une réservation en cours et deux instances ne prennent pas le
     * même don. Une seule instruction : l'ancien rayon est lu avant la mise à jour.
     */
    public List<Widened> widenDue(Instant now, Instant createdBefore, int widenedRadiusKm, int limit) {
        return jdbc.sql("""
                WITH due AS (
                    SELECT id, radius_km FROM donations
                    WHERE status = 'AVAILABLE' AND radius_km < :widenedKm
                      AND created_at <= :createdBefore AND expire_at > :now
                    ORDER BY created_at
                    LIMIT :limit
                    FOR UPDATE SKIP LOCKED)
                UPDATE donations d
                SET radius_km = :widenedKm, version = d.version + 1, updated_at = :now
                FROM due
                WHERE d.id = due.id
                RETURNING d.id, d.title, d.type, d.weight_kg, d.expire_at,
                          public.ST_Y(CAST(d.location AS public.geometry)) AS lat,
                          public.ST_X(CAST(d.location AS public.geometry)) AS lng,
                          due.radius_km AS previous_radius_km
                """)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .param("createdBefore", OffsetDateTime.ofInstant(createdBefore, ZoneOffset.UTC))
                .param("widenedKm", widenedRadiusKm)
                .param("limit", limit)
                .query((rs, rowNum) -> new Widened(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        rs.getString("type"),
                        rs.getBigDecimal("weight_kg"),
                        rs.getObject("expire_at", OffsetDateTime.class).toInstant(),
                        rs.getDouble("lat"),
                        rs.getDouble("lng"),
                        rs.getInt("previous_radius_km")))
                .list();
    }
}
