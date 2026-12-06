package ma.n3awen.core.user.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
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

        boolean found = profiles.update(userId, name, trimmedKeepingEmpty(req.phone()), trimmedKeepingEmpty(req.quartier()),
                trimmedKeepingEmpty(req.address()), req.locale(), req.photoKey(), removePhoto,
                req.geolocationConsent(), clock.instant());
        if (!found) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        return get(userId);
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
