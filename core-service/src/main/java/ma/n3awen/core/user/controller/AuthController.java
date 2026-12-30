package ma.n3awen.core.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.dto.ForgotPasswordRequest;
import ma.n3awen.core.user.dto.LoginRequest;
import ma.n3awen.core.user.dto.RefreshRequest;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.dto.RegisterResponse;
import ma.n3awen.core.user.dto.ResendConfirmationRequest;
import ma.n3awen.core.user.dto.ResetPasswordRequest;
import ma.n3awen.core.user.dto.TokenResponse;
import ma.n3awen.core.user.service.AuthService;
import ma.n3awen.core.user.service.PasswordService;
import ma.n3awen.core.user.service.RegistrationService;
import org.springframework.http.HttpStatus;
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

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request);
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return auth.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        auth.logout(request.refreshToken());
    }
}
