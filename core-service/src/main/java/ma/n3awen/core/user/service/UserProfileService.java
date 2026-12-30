package ma.n3awen.core.user.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.geo.Quartiers;
import ma.n3awen.core.user.dto.UpdateProfileRequest;
import ma.n3awen.core.user.dto.UserProfileResponse;
import ma.n3awen.core.user.repository.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-04 : consulter et modifier son profil (jamais l'email ni le type de compte). */
@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final UserProfileRepository profiles;
    private final Clock clock;

    @Transactional(readOnly = true)
    public UserProfileResponse get(UUID userId) {
        return profiles.find(userId).orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }

    @Transactional
    public UserProfileResponse update(UUID userId, UpdateProfileRequest req) {
        String name = trimmedOrNull(req.name());
        if (req.name() != null && name == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "name : ne peut pas être vide");
        }
        boolean removePhoto = Boolean.TRUE.equals(req.removePhoto());
        if (removePhoto && req.photoKey() != null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "photoKey et removePhoto ne peuvent pas être donnés ensemble");
        }
        PhotoKeys.requireOwned(userId, req.photoKey());

        boolean found = profiles.update(userId, name, trimmedKeepingEmpty(req.phone()), quartier(userId, req.quartier()),
                trimmedKeepingEmpty(req.address()), req.locale(), req.photoKey(), removePhoto,
                req.geolocationConsent(), clock.instant());
        if (!found) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        if (req.donorCategory() != null
                && !profiles.updateDonorCategory(userId, req.donorCategory().name(), clock.instant())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "donorCategory : réservé aux donateurs");
        }
        return get(userId);
    }

    /**
     * null = inchangé ; vide = effacer ; sinon un quartier de la liste, enregistré sous son nom officiel. Un compte
     * créé avant la liste garde sa valeur libre tant qu'elle n'est pas modifiée (l'écran la renvoie telle quelle).
     */
    private String quartier(UUID userId, String value) {
        String trimmed = trimmedKeepingEmpty(value);
        if (trimmed == null || trimmed.isEmpty()) {
            return trimmed;
        }
        return Quartiers.canonical(trimmed).orElseGet(() -> {
            boolean unchanged = profiles.find(userId).map(UserProfileResponse::quartier).filter(trimmed::equals)
                    .isPresent();
            if (!unchanged) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "quartier : choisir un quartier de la liste");
            }
            return trimmed;
        });
    }

    /** null = inchangé ; chaîne vide (ou espaces) = effacer le champ. */
    private static String trimmedKeepingEmpty(String value) {
        return value == null ? null : value.trim();
    }

    private static String trimmedOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
