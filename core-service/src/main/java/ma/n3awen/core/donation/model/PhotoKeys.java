package ma.n3awen.core.donation.model;

import java.util.UUID;
import java.util.regex.Pattern;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;

/**
 * Clés des photos de dons dans MinIO : {@code photos/<donorId>/<uuid>.jpg}.
 * Une clé n'est acceptée sur un don que si elle vient d'un envoi de ce donateur (US-08).
 */
public final class PhotoKeys {

    private static final String UUID_RE = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern KEY = Pattern.compile("photos/(" + UUID_RE + ")/" + UUID_RE + "\\.jpg");

    private PhotoKeys() {
    }

    public static String newKey(UUID donorId) {
        return "photos/" + donorId + "/" + UUID.randomUUID() + ".jpg";
    }

    public static boolean isValid(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    /** URL publique relative servie par core-service ; null si le don n'a pas de photo. */
    public static String urlOf(String key) {
        return key == null || key.isBlank() ? null : "/api/" + key;
    }

    /** null = pas de photo (accepté). Sinon la clé doit être bien formée et appartenir à ce donateur. */
    public static void requireOwned(UUID donorId, String key) {
        if (key == null) {
            return;
        }
        var m = KEY.matcher(key);
        if (!m.matches() || !m.group(1).equals(donorId.toString())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "photoKey : photo inconnue, envoyez-la d'abord");
        }
    }
}
