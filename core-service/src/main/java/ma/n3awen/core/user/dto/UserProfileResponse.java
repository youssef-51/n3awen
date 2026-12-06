package ma.n3awen.core.user.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.model.VerificationStatus;

/** US-04 : profil de l'utilisateur connecté. verificationStatus : uniquement pour une association. */
public record UserProfileResponse(
        UUID id,
        UserType type,
        AccountStatus status,
        String name,
        String email,
        String phone,
        String quartier,
        String address,
        Double latitude,
        Double longitude,
        int points,
        Instant blockedUntil,
        String locale,
        String photoUrl,
        boolean geolocationConsent,
        Instant geolocationConsentAt,
        List<String> badges,
        VerificationStatus verificationStatus) {
}
