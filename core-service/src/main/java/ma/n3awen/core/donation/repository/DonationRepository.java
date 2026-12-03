package ma.n3awen.core.donation.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.entity.Donation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DonationRepository extends JpaRepository<Donation, UUID> {

    /** Anti-abus : nombre de dons créés par un donateur depuis une date. */
    long countByDonorIdAndCreatedAtAfter(UUID donorId, Instant since);

    /** Insère un don AVAILABLE ; ST_MakePoint attend (longitude, latitude). allergens : littéral Postgres "{A,B}" ou null. */
    @Modifying
    @Query(value = """
            INSERT INTO donations (id, donor_id, title, description, type, quantity, weight_kg, storage,
                                   allergens, photo_key, location, expire_at, status, radius_km, version,
                                   created_at, updated_at)
            VALUES (:id, :donorId, :title, :description, :type, :quantity, :weightKg, :storage,
                    CAST(:allergens AS varchar(50)[]), :photoKey,
                    CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography),
                    :expireAt, 'AVAILABLE', :radiusKm, 0, :now, :now)
            """, nativeQuery = true)
    int insert(@Param("id") UUID id,
               @Param("donorId") UUID donorId,
               @Param("title") String title,
               @Param("description") String description,
               @Param("type") String type,
               @Param("quantity") int quantity,
               @Param("weightKg") BigDecimal weightKg,
               @Param("storage") String storage,
               @Param("allergens") String allergens,
               @Param("photoKey") String photoKey,
               @Param("lat") double lat,
               @Param("lng") double lng,
               @Param("expireAt") Instant expireAt,
               @Param("radiusKm") int radiusKm,
               @Param("now") Instant now);
}
