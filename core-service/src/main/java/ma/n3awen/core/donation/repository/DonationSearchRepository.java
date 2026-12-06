package ma.n3awen.core.donation.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.dto.DonationSearchCriteria;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.model.StorageType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Recherche des dons autour d'une position (PostGIS). Requête native en lecture seule :
 * ST_DWithin utilise l'index GIST idx_donations_location, ST_Distance donne la distance en mètres (geography).
 */
@Repository
@RequiredArgsConstructor
public class DonationSearchRepository {

    /** Filtre commun à la liste et au comptage. */
    private static final String FROM_WHERE = """
            FROM donations d
            JOIN users u ON u.id = d.donor_id
            WHERE d.status = 'AVAILABLE'
              AND d.expire_at > :now
              AND public.ST_DWithin(d.location,
                    CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography),
                    :radiusMeters)
              AND (CAST(:type AS varchar) IS NULL OR d.type = :type)
              AND (CAST(:urgentBefore AS timestamptz) IS NULL OR d.expire_at <= :urgentBefore)
            """;

    private final JdbcClient jdbc;

    public List<DonationDetailResponse> search(DonationSearchCriteria c, Instant now, Instant urgentBefore) {
        // Tri par défaut : distance croissante puis heure limite la plus proche (CDC US-10).
        String orderBy = "expireAt".equals(c.sort()) ? "d.expire_at, distance_m" : "distance_m, d.expire_at";
        return jdbc.sql("""
                SELECT d.id, d.title, d.type, d.quantity, d.weight_kg, d.expire_at, d.status, d.created_at,
                       d.description, d.storage, d.allergens, d.photo_key,
                       public.ST_Y(CAST(d.location AS public.geometry)) AS lat,
                       public.ST_X(CAST(d.location AS public.geometry)) AS lng,
                       public.ST_Distance(d.location,
                           CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography)) AS distance_m,
                       u.name AS donor_name
                """ + FROM_WHERE + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset")
                .params(commonParams(c, now, urgentBefore))
                .param("limit", c.size())
                .param("offset", (long) c.page() * c.size())
                .query((rs, rowNum) -> new DonationDetailResponse(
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
                        null, // le téléphone n'apparaît jamais dans la liste
                        false))
                .list();
    }

    public long count(DonationSearchCriteria c, Instant now, Instant urgentBefore) {
        return jdbc.sql("SELECT count(*) " + FROM_WHERE)
                .params(commonParams(c, now, urgentBefore))
                .query(Long.class)
                .single();
    }

    private static java.util.Map<String, Object> commonParams(DonationSearchCriteria c, Instant now, Instant urgentBefore) {
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        params.put("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        params.put("lat", c.lat());
        params.put("lng", c.lng());
        params.put("radiusMeters", c.radiusKm() * 1000.0);
        params.put("type", c.type() == null ? null : c.type().name());
        params.put("urgentBefore", urgentBefore == null ? null : OffsetDateTime.ofInstant(urgentBefore, ZoneOffset.UTC));
        return params;
    }

    private static List<String> toList(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }
}
