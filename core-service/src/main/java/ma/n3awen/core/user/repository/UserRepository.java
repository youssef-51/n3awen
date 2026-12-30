package ma.n3awen.core.user.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * Insère un compte avec sa position (colonne geography, non mappée dans l'entité).
     * ST_MakePoint attend (longitude, latitude).
     */
    @Modifying
    @Query(value = """
            INSERT INTO users (id, type, status, name, email, email_verified, phone, password_hash,
                               quartier, address, location, locale, donor_category, created_at, updated_at)
            VALUES (:id, :type, :status, :name, :email, FALSE, :phone, :passwordHash,
                    :quartier, :address,
                    CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography),
                    :locale, :donorCategory, :now, :now)
            """, nativeQuery = true)
    int insert(@Param("id") UUID id,
               @Param("type") String type,
               @Param("status") String status,
               @Param("name") String name,
               @Param("email") String email,
               @Param("phone") String phone,
               @Param("passwordHash") String passwordHash,
               @Param("quartier") String quartier,
               @Param("address") String address,
               @Param("lat") double lat,
               @Param("lng") double lng,
               @Param("locale") String locale,
               @Param("donorCategory") String donorCategory,
               @Param("now") Instant now);

    @Modifying
    @Query("update User u set u.status = :status, u.updatedAt = :now where u.id = :id")
    int updateStatus(@Param("id") UUID id, @Param("status") AccountStatus status, @Param("now") Instant now);

    @Modifying
    @Query("update User u set u.passwordHash = :hash, u.updatedAt = :now where u.id = :id")
    int updatePassword(@Param("id") UUID id, @Param("hash") String hash, @Param("now") Instant now);

    @Modifying
    @Query("update User u set u.emailVerified = true, u.updatedAt = :now where u.id = :id")
    int markEmailVerified(@Param("id") UUID id, @Param("now") Instant now);

    /** Position du compte (lat/lng extraits de la colonne geography). */
    @Query(value = """
            SELECT public.ST_Y(CAST(location AS public.geometry)) AS lat,
                   public.ST_X(CAST(location AS public.geometry)) AS lng
            FROM users WHERE id = :id
            """, nativeQuery = true)
    Optional<LocationView> findLocation(@Param("id") UUID id);

    interface LocationView {
        Double getLat();

        Double getLng();
    }
}
