package ma.n3awen.core.shared.exception;

import java.util.Map;

/** Erreur métier : traduite en réponse JSON standard par GlobalExceptionHandler. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final Map<String, Object> details;

    public BusinessException(ErrorCode code) {
        this(code, code.name());
    }

    public BusinessException(ErrorCode code, String message) {
        this(code, message, null);
    }

    /** details : informations lisibles par le frontend (ex. blockedUntil), ou null. */
    public BusinessException(ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details;
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> details() {
        return details;
    }
}
