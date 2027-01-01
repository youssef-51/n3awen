package ma.n3awen.core.user.controller;

import java.time.Duration;
import ma.n3awen.core.user.dto.AccessTokenResponse;
import ma.n3awen.core.user.dto.TokenResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Cookie du refresh token : HttpOnly (le JavaScript de la page ne peut pas le lire, même avec une faille XSS),
 * SameSite=Strict (le navigateur ne l'envoie pas depuis un autre site : pas de CSRF sur /auth/refresh) et limité
 * au chemin /api/auth. Secure en production (HTTPS), désactivé en local où l'on travaille en http.
 */
@Component
public class RefreshCookie {

    public static final String NAME = "n3awen_refresh";
    static final String PATH = "/api/auth";

    private final boolean secure;
    private final Duration maxAge;

    public RefreshCookie(@Value("${n3awen.jwt.cookie-secure:false}") boolean secure,
                         @Value("${n3awen.jwt.refresh-token-ttl:7d}") Duration maxAge) {
        this.secure = secure;
        this.maxAge = maxAge;
    }

    public ResponseCookie create(String refreshToken) {
        return base(refreshToken).maxAge(maxAge).build();
    }

    /** Cookie expiré : le navigateur le supprime. */
    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    /** Réponse de session : access token dans le corps, refresh token dans le cookie. */
    public ResponseEntity<AccessTokenResponse> session(TokenResponse session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, create(session.refreshToken()).toString())
                .body(AccessTokenResponse.of(session));
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure).sameSite("Strict").path(PATH);
    }
}
