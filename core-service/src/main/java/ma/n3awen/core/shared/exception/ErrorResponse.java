package ma.n3awen.core.shared.exception;

import java.time.Instant;

/** Format d'erreur commun à toute l'API (voir CDC, section 13.1). */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path) {
}
