package ma.n3awen.core.shared.exception;

import java.time.Instant;
import java.util.Map;

/**
 * Format d'erreur commun à toute l'API (voir CDC, section 13.1).
 * details : champ optionnel (null le plus souvent), ex. {"blockedUntil": "..."} pour ASSOCIATION_BLOCKED.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        Map<String, Object> details) {

    public ErrorResponse(Instant timestamp, int status, String code, String message, String path) {
        this(timestamp, status, code, message, path, null);
    }
}
