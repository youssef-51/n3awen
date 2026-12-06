package ma.n3awen.core.donation.service;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.PhotoUploadResponse;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.PhotoStorage;
import org.springframework.stereotype.Service;

/**
 * US-08 : envoi et lecture des photos de dons. L'envoi est un geste à part (POST /api/donations/photo) :
 * le donateur obtient une clé, qu'il joint ensuite à la création ou à la modification du don.
 */
@Service
@RequiredArgsConstructor
public class DonationPhotoService {

    static final int MAX_BYTES = 5 * 1024 * 1024;

    private final PhotoStorage storage;

    public PhotoUploadResponse upload(UUID donorId, byte[] content) {
        if (content == null || content.length == 0) {
            throw invalid("Fichier vide");
        }
        if (content.length > MAX_BYTES) {
            throw invalid("Fichier trop volumineux (5 Mo maximum)");
        }
        byte[] clean;
        try {
            clean = ImageSanitizer.toCleanJpeg(content);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }
        String key = PhotoKeys.newKey(donorId);
        storage.store(key, clean, "image/jpeg");
        return new PhotoUploadResponse(key, PhotoKeys.urlOf(key));
    }

    /** Octets d'une photo ; vide si la clé n'a pas le format attendu ou si la photo n'existe pas. */
    public Optional<byte[]> read(String key) {
        return PhotoKeys.isValid(key) ? storage.load(key) : Optional.empty();
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_IMAGE, message);
    }
}
