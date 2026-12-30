package ma.n3awen.core.user.repository;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.user.dto.EarnedBadge;
import ma.n3awen.core.user.dto.UserProfileResponse;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.model.VerificationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Lecture et modification du profil (US-04) en SQL natif : la colonne geography et les colonnes de profil. */
@Repository
@RequiredArgsConstructor
public class UserProfileRepository {

    private final JdbcClient jdbc;

    public Optional<UserProfileResponse> find(UUID userId) {
        Optional<UserProfileResponse> profile = jdbc.sql("""
                SELECT u.id, u.type, u.status, u.name, u.email, u.phone, u.quartier, u.address,
                       public.ST_Y(CAST(u.location AS public.geometry)) AS lat,
                       public.ST_X(CAST(u.location AS public.geometry)) AS lng,
                       u.points, u.blocked_until, u.locale, u.photo_key, u.geolocation_consent_at,
                       ap.verification_status, u.donor_category
                FROM users u LEFT JOIN association_profiles ap ON ap.user_id = u.id
                WHERE u.id = :id
                """)
                .param("id", userId)
                .query((rs, i) -> {
                    OffsetDateTime blocked = rs.getObject("blocked_until", OffsetDateTime.class);
                    OffsetDateTime consent = rs.getObject("geolocation_consent_at", OffsetDateTime.class);
                    String verification = rs.getString("verification_status");
                    String category = rs.getString("donor_category");
                    return new UserProfileResponse(
                            rs.getObject("id", UUID.class),
                            UserType.valueOf(rs.getString("type")),
                            AccountStatus.valueOf(rs.getString("status")),
                            rs.getString("name"),
                            rs.getString("email"),
                            rs.getString("phone"),
                            rs.getString("quartier"),
                            rs.getString("address"),
                            rs.getDouble("lat"),
                            rs.getDouble("lng"),
                            rs.getInt("points"),
                            blocked == null ? null : blocked.toInstant(),
                            rs.getString("locale"),
                            PhotoKeys.urlOf(rs.getString("photo_key")),
                            consent != null,
                            consent == null ? null : consent.toInstant(),
                            List.of(),
                            List.of(),
                            verification == null ? null : VerificationStatus.valueOf(verification),
                            category == null ? null : DonorCategory.valueOf(category));
                })
                .optional();
        return profile.map(p -> withBadges(p, badges(userId), earnedBadges(userId)));
    }

    private static UserProfileResponse withBadges(UserProfileResponse p, List<String> badges,
                                                  List<EarnedBadge> earnedBadges) {
        return new UserProfileResponse(p.id(), p.type(), p.status(), p.name(), p.email(), p.phone(), p.quartier(),
                p.address(), p.latitude(), p.longitude(), p.points(), p.blockedUntil(), p.locale(), p.photoUrl(),
                p.geolocationConsent(), p.geolocationConsentAt(), badges, earnedBadges, p.verificationStatus(),
                p.donorCategory());
    }

    /** Badges obtenus avec leur nom et leur date, du plus ancien au plus récent (à date égale, le seuil le plus bas). */
    public List<EarnedBadge> earnedBadges(UUID userId) {
        return jdbc.sql("""
                SELECT ub.badge_code, b.name, b.threshold_kg, ub.earned_at
                FROM user_badges ub JOIN badges b ON b.code = ub.badge_code
                WHERE ub.user_id = :id
                ORDER BY ub.earned_at, b.threshold_kg
                """)
                .param("id", userId)
                .query((rs, i) -> new EarnedBadge(rs.getString("badge_code"), rs.getString("name"),
                        rs.getInt("threshold_kg"), rs.getObject("earned_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    public List<String> badges(UUID userId) {
        return jdbc.sql("SELECT badge_code FROM user_badges WHERE user_id = :id ORDER BY earned_at")
                .param("id", userId).query(String.class).list();
    }

    /** Change la catégorie d'un donateur. @return false si le compte n'existe pas ou n'est pas un donateur */
    public boolean updateDonorCategory(UUID userId, String category, Instant now) {
        return jdbc.sql("UPDATE users SET donor_category = :category, updated_at = :now WHERE id = :id AND type = 'DONOR'")
                .param("id", userId)
                .param("category", category)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }

    /**
     * Met à jour les champs fournis (null = inchangé ; chaîne vide = effacer phone, quartier, address) en un seul UPDATE.
     * Consentement : true garde la date du premier consentement, false la supprime ; null ne change rien.
     * @return false si le compte n'existe pas
     */
    public boolean update(UUID userId, String name, String phone, String quartier, String address, String locale,
                          String photoKey, boolean removePhoto, Boolean geolocationConsent, Instant now) {
        return jdbc.sql("""
                UPDATE users SET
                    name = COALESCE(:name, name),
                    phone = CASE WHEN CAST(:phone AS varchar) IS NULL THEN phone WHEN :phone = '' THEN NULL ELSE :phone END,
                    quartier = CASE WHEN CAST(:quartier AS varchar) IS NULL THEN quartier WHEN :quartier = '' THEN NULL ELSE :quartier END,
                    address = CASE WHEN CAST(:address AS varchar) IS NULL THEN address WHEN :address = '' THEN NULL ELSE :address END,
                    locale = COALESCE(:locale, locale),
                    photo_key = CASE WHEN :removePhoto THEN NULL ELSE COALESCE(:photoKey, photo_key) END,
                    geolocation_consent_at = CASE
                        WHEN CAST(:consent AS boolean) IS NULL THEN geolocation_consent_at
                        WHEN CAST(:consent AS boolean) THEN COALESCE(geolocation_consent_at, :now)
                        ELSE NULL END,
                    updated_at = :now
                WHERE id = :id
                """)
                .param("id", userId)
                .param("name", name, Types.VARCHAR)
                .param("phone", phone, Types.VARCHAR)
                .param("quartier", quartier, Types.VARCHAR)
                .param("address", address, Types.VARCHAR)
                .param("locale", locale, Types.VARCHAR)
                .param("photoKey", photoKey, Types.VARCHAR)
                .param("removePhoto", removePhoto)
                .param("consent", geolocationConsent, Types.BOOLEAN)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }
}
