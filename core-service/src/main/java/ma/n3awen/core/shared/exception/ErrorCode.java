package ma.n3awen.core.shared.exception;

import org.springframework.http.HttpStatus;

/** Codes d'erreur métier renvoyés au frontend (champ "code" de la réponse d'erreur). */
public enum ErrorCode {

    // Comptes
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT),
    EMAIL_NOT_CONFIRMED(HttpStatus.FORBIDDEN),
    ACCOUNT_NOT_ACTIVE(HttpStatus.FORBIDDEN),
    REGISTRATION_NUMBER_TAKEN(HttpStatus.CONFLICT),
    ASSOCIATION_BLOCKED(HttpStatus.FORBIDDEN),
    VERIFICATION_NOT_EDITABLE(HttpStatus.CONFLICT),
    VERIFICATION_NOT_PENDING(HttpStatus.CONFLICT),
    ASSOCIATION_NOT_FOUND(HttpStatus.NOT_FOUND),
    ASSOCIATION_NOT_BLOCKED(HttpStatus.CONFLICT),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED),
    CURRENT_PASSWORD_INVALID(HttpStatus.BAD_REQUEST),
    ACCOUNT_BLOCKED(HttpStatus.FORBIDDEN),
    ACCOUNT_SUSPENDED(HttpStatus.UNAUTHORIZED),
    ACCOUNT_BANNED(HttpStatus.UNAUTHORIZED),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND),
    REPORT_ALREADY_FILED(HttpStatus.CONFLICT),
    REPORT_NOT_FOUND(HttpStatus.NOT_FOUND),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT),

    // Dons et réservations
    DONATION_NOT_FOUND(HttpStatus.NOT_FOUND),
    DONATION_NOT_AVAILABLE(HttpStatus.CONFLICT),
    DONATION_NOT_EDITABLE(HttpStatus.CONFLICT),
    DONATION_RATE_LIMIT(HttpStatus.TOO_MANY_REQUESTS),
    INVALID_IMAGE(HttpStatus.BAD_REQUEST),
    TOO_MANY_ACTIVE_RESERVATIONS(HttpStatus.CONFLICT),
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT),
    RESERVATION_NOT_ACTIVE(HttpStatus.CONFLICT),
    INVALID_PICKUP_CODE(HttpStatus.UNPROCESSABLE_ENTITY),
    INVALID_QR_TOKEN(HttpStatus.UNPROCESSABLE_ENTITY),
    DISPUTE_NOT_ALLOWED(HttpStatus.CONFLICT),
    DISPUTE_WINDOW_CLOSED(HttpStatus.CONFLICT),
    DISPUTE_ALREADY_FILED(HttpStatus.CONFLICT),
    NO_PENDING_DISPUTE(HttpStatus.CONFLICT),
    DISPUTE_DONATION_TAKEN(HttpStatus.CONFLICT),
    PICKUP_CODE_LOCKED(HttpStatus.TOO_MANY_REQUESTS),

    // Général
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
