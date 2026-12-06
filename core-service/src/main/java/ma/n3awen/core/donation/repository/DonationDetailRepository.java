package ma.n3awen.core.donation.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.model.StorageType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lecture d'un don avec son donateur et la distance au demandeur (US-11). Requête native en lecture seule. */
@Repository
@RequiredArgsConstructor
public class DonationDetailRepository {

    /** Don trouvé et identifiant de son donateur (le service décide qui a le droit de le voir). */
    public record Found(DonationDetailResponse detail, UUID donorId) {
    }

    private final JdbcClient jdbc;

    /**
     * @param lat position du demandeur, ou null pour utiliser l'adresse enregistrée sur son compte
     * @param lng idem
     */
    public Optional<Found> find(UUID donationId, UUID viewerId, Double lat, Double lng) {
        return jdbc.sql("""
                SELECT d.id, d.donor_id, d.title, d.type, d.quantity, d.weight_kg, d.expire_at, d.status,
                       d.created_at, d.description, d.storage, d.allergens, d.photo_key,
                       public.ST_Y(CAST(d.location AS public.geometry)) AS lat,
                       public.ST_X(CAST(d.location AS public.geometry)) AS lng,
                       public.ST_Distance(d.location, COALESCE(
                           CAST(public.ST_SetSRID(public.ST_MakePoint(
                               CAST(:lng AS double precision), CAST(:lat AS double precision)), 4326)
                               AS public.geography),
                           v.location)) AS distance_m,
                       u.name AS donor_name,
                       r.id IS NOT NULL AS reserved_by_me,
                       CASE WHEN r.id IS NOT NULL THEN u.phone END AS donor_phone
                FROM donations d
                JOIN users u ON u.id = d.donor_id
                JOIN users v ON v.id = :viewerId
                LEFT JOIN reservations r ON r.donation_id = d.id
                     AND r.association_id = :viewerId AND r.status IN ('ACTIVE', 'COLLECTED')
                WHERE d.id = :id
                """)
                .param("id", donationId)
                .param("viewerId", viewerId)
                .param("lat", lat)
                .param("lng", lng)
                .query((rs, rowNum) -> new Found(
                        new DonationDetailResponse(
                                rs.getObject("id", UUID.class),
                                rs.getString("title"),
                                DonationType.valueOf(rs.getString("type")),
                                rs.getInt("quantity"),
                                rs.getBigDecimal("weight_kg"),
                                rs.getObject("expire_at", OffsetDateTime.class).toInstant(),
                                DonationStatus.valueOf(rs.getString("status")),
                                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                                rs.getString("description"),
                                rs.getString("storage") == null ? null : StorageType.valueOf(rs.getString("storage")),
                                toList(rs.getArray("allergens")),
                                PhotoKeys.urlOf(rs.getString("photo_key")),
                                rs.getDouble("lat"),
                                rs.getDouble("lng"),
                                Math.round(rs.getDouble("distance_m") / 10.0) / 100.0, // km, 2 décimales
                                rs.getString("donor_name"),
                                rs.getString("donor_phone"),
                                rs.getBoolean("reserved_by_me")),
                        rs.getObject("donor_id", UUID.class)))
                .optional();
    }

    private static List<String> toList(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }
}
