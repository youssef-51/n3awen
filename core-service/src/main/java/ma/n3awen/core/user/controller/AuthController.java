package ma.n3awen.core.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.AccessTokenResponse;
import ma.n3awen.core.user.dto.ForgotPasswordRequest;
import ma.n3awen.core.user.dto.LoginRequest;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.dto.RegisterResponse;
import ma.n3awen.core.user.dto.ResendConfirmationRequest;
import ma.n3awen.core.user.dto.ResetPasswordRequest;
import ma.n3awen.core.user.service.AuthService;
import ma.n3awen.core.user.service.PasswordService;
import ma.n3awen.core.user.service.RegistrationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints publics /api/auth/** (US-01, US-02). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class AuthController {

    private final RegistrationService registration;
    private final AuthService auth;
    private final PasswordService passwords;
    private final RefreshCookie refreshCookie;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return registration.register(request);
    }

    @GetMapping("/confirm-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmEmail(@RequestParam String token) {
        registration.confirmEmail(token);
    }

    @PostMapping("/resend-confirmation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendConfirmation(@Valid @RequestBody ResendConfirmationRequest request) {
        registration.resendConfirmation(request.email());
    }

    /** Mot de passe oublié : répond toujours 204, que l'adresse ait un compte ou non. */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwords.requestReset(request.email());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwords.reset(request.token(), request.newPassword());
    }

    /** Access token dans le corps ; refresh token dans un cookie HttpOnly (voir RefreshCookie). */
    @PostMapping("/login")
    public ResponseEntity<AccessTokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return refreshCookie.session(auth.login(request));
    }

    /** Renouvelle la session à partir du cookie : pas de corps de requête, le JavaScript n'a jamais le refresh token. */
    @PostMapping("/refresh")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 512) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }
        return refreshCookie.session(auth.refresh(refreshToken));
    }

    /** Révoque le refresh token du cookie (s'il y en a un) et efface le cookie. Répond 204 dans tous les cas. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank() && refreshToken.length() <= 512) {
            auth.logout(refreshToken);
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear().toString()).build();
    }
}
