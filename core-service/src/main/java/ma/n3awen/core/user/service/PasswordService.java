package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.TokenResponse;
import ma.n3awen.core.user.entity.PasswordResetToken;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.event.PasswordResetRequested;
import ma.n3awen.core.user.repository.PasswordResetTokenRepository;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Mot de passe oublié (lien par email, 1 h) et changement du mot de passe par un utilisateur connecté. */
@Service
@RequiredArgsConstructor
public class PasswordService {

    static final Duration RESET_TTL = Duration.ofHours(1);
    /** Délai minimal entre deux liens envoyés au même compte : empêche d'inonder une boîte mail. */
    static final Duration RESET_COOLDOWN = Duration.ofSeconds(60);

    private final UserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final AuthService auth;
    private final Clock clock;
    private final N3awenProperties props;
    private final ApplicationEventPublisher events;

    /**
     * Envoie un lien de réinitialisation. La réponse est toujours la même, que l'adresse ait un compte ou non :
     * on ne révèle pas quelles adresses sont inscrites. Un compte dont l'email n'est pas confirmé n'est pas concerné
     * (il doit d'abord recevoir le lien de confirmation).
     */
    @Transactional
    public void requestReset(String rawEmail) {
        Instant now = clock.instant();
        users.findByEmailIgnoreCase(rawEmail.trim()).ifPresent(user -> {
            if (!user.isEmailVerified()) {
                return;
            }
            boolean tooSoon = resetTokens.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
                    .map(last -> last.getCreatedAt().plus(RESET_COOLDOWN).isAfter(now))
                    .orElse(false);
            if (tooSoon) {
                return;
            }
            resetTokens.invalidateAllFor(user.getId());
            String token = TokenHasher.newToken();
            resetTokens.save(new PasswordResetToken(UUID.randomUUID(), user.getId(), TokenHasher.hash(token),
                    now.plus(RESET_TTL), now));
            // L'email part après le commit (PasswordResetEmailSender), jamais par Kafka : le jeton est un secret.
            events.publishEvent(new PasswordResetRequested(user.getEmail(), user.getName(), user.getLocale(),
                    props.publicBaseUrl() + "/reset-password?token=" + token));
        });
    }

    /** Choisit un nouveau mot de passe avec le lien reçu. Toutes les sessions ouvertes sont fermées. */
    @Transactional
    public void reset(String token, String newPassword) {
        PasswordResetToken stored = resetTokens.findByTokenHash(TokenHasher.hash(token))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN, "Lien invalide"));
        Instant now = clock.instant();
        if (stored.isUsed() || stored.getExpiresAt().isBefore(now)) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN, "Lien expiré ou déjà utilisé");
        }
        User user = users.findById(stored.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN, "Lien invalide"));
        stored.markUsed();
        resetTokens.invalidateAllFor(user.getId());
        users.updatePassword(user.getId(), passwordEncoder.encode(newPassword), now);
        refreshTokens.revokeAllForUser(user.getId());
    }

    /**
     * Change le mot de passe d'un utilisateur connecté. Les autres appareils sont déconnectés ; celui-ci reçoit une
     * nouvelle session pour rester connecté.
     */
    @Transactional
    public TokenResponse change(UUID userId, String currentPassword, String newPassword) {
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.CURRENT_PASSWORD_INVALID);
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Le nouveau mot de passe doit être différent de l'actuel");
        }
        users.updatePassword(userId, passwordEncoder.encode(newPassword), clock.instant());
        resetTokens.invalidateAllFor(userId);
        refreshTokens.revokeAllForUser(userId);
        return auth.issue(user);
    }
}
