package ma.n3awen.core.shared.exception;

/** Erreur métier : traduite en réponse JSON standard par GlobalExceptionHandler. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code) {
        this(code, code.name());
    }

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
