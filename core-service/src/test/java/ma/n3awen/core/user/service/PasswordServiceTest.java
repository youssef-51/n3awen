package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.TokenResponse;
import ma.n3awen.core.user.entity.PasswordResetToken;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.event.PasswordResetRequested;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.PasswordResetTokenRepository;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetTokenRepository resetTokens = mock(PasswordResetTokenRepository.class);
    private final RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final AuthService auth = mock(AuthService.class);
    private final N3awenProperties props = mock(N3awenProperties.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PasswordService service = new PasswordService(users, resetTokens, refreshTokens, encoder, auth,
            Clock.fixed(NOW, ZoneOffset.UTC), props, events);

    private User account(boolean emailVerified) {
        return new User(USER_ID, UserType.DONOR, AccountStatus.ACTIVE, "Karim", "karim@test.ma", emailVerified,
                encoder.encode("ancien-mdp-1"), "ar");
    }

    private void givenAccount(boolean emailVerified) {
        User user = account(emailVerified);
        when(users.findByEmailIgnoreCase("karim@test.ma")).thenReturn(Optional.of(user));
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    private static PasswordResetToken tokenCreatedAt(Instant createdAt, Instant expiresAt) {
        return new PasswordResetToken(UUID.randomUUID(), USER_ID, "hash", expiresAt, createdAt);
    }

    // --- Demande de lien ---

    @Test
    void request_sends_a_link_valid_one_hour_and_cancels_the_previous_ones() {
        givenAccount(true);
        when(resetTokens.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(tokenCreatedAt(NOW.minusSeconds(3600), NOW.plusSeconds(10))));

        service.requestReset("  karim@test.ma ");

        verify(resetTokens).invalidateAllFor(USER_ID);
        var saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(resetTokens).save(saved.capture());
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(PasswordService.RESET_TTL));
        var event = ArgumentCaptor.forClass(PasswordResetRequested.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().email()).isEqualTo("karim@test.ma");
        assertThat(event.getValue().locale()).isEqualTo("ar");
        assertThat(event.getValue().link()).contains("/reset-password?token=").doesNotEndWith("token=");
    }

    @Test
    void request_waits_one_minute_between_two_links() {
        givenAccount(true);
        when(resetTokens.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(tokenCreatedAt(NOW.minusSeconds(30), NOW.plusSeconds(3570))));

        service.requestReset("karim@test.ma");

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void request_ignores_an_account_whose_email_is_not_confirmed() {
        givenAccount(false);

        service.requestReset("karim@test.ma");

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void request_does_not_reveal_unknown_addresses() {
        when(users.findByEmailIgnoreCase("inconnu@test.ma")).thenReturn(Optional.empty());

        service.requestReset("inconnu@test.ma");

        verify(events, never()).publishEvent(any(Object.class));
    }

    // --- Nouveau mot de passe avec le lien ---

    private void givenLink(String token, PasswordResetToken stored) {
        when(resetTokens.findByTokenHash(TokenHasher.hash(token))).thenReturn(Optional.of(stored));
    }

    @Test
    void reset_changes_the_password_uses_the_link_and_closes_every_session() {
        givenAccount(true);
        PasswordResetToken stored = tokenCreatedAt(NOW.minusSeconds(600), NOW.plusSeconds(3000));
        givenLink("jeton", stored);

        service.reset("jeton", "nouveau-mdp-2");

        assertThat(stored.isUsed()).isTrue();
        var hash = ArgumentCaptor.forClass(String.class);
        verify(users).updatePassword(eq(USER_ID), hash.capture(), eq(NOW));
        assertThat(encoder.matches("nouveau-mdp-2", hash.getValue())).isTrue();
        verify(refreshTokens).revokeAllForUser(USER_ID);
    }

    @Test
    void reset_refuses_an_expired_link() {
        PasswordResetToken stored = tokenCreatedAt(NOW.minusSeconds(7200), NOW.minusSeconds(3600));
        givenLink("jeton", stored);

        assertThatThrownBy(() -> service.reset("jeton", "nouveau-mdp-2"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_TOKEN));
        verify(users, never()).updatePassword(any(), anyString(), any());
    }

    @Test
    void reset_refuses_a_link_that_was_already_used() {
        PasswordResetToken stored = tokenCreatedAt(NOW.minusSeconds(600), NOW.plusSeconds(3000));
        stored.markUsed();
        givenLink("jeton", stored);

        assertThatThrownBy(() -> service.reset("jeton", "nouveau-mdp-2"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_TOKEN));
        verify(users, never()).updatePassword(any(), anyString(), any());
    }

    @Test
    void reset_refuses_an_unknown_link() {
        when(resetTokens.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reset("inconnu", "nouveau-mdp-2"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_TOKEN));
    }

    // --- Changement par un utilisateur connecté ---

    @Test
    void change_needs_the_current_password() {
        givenAccount(true);

        assertThatThrownBy(() -> service.change(USER_ID, "mauvais-mdp", "nouveau-mdp-2"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.CURRENT_PASSWORD_INVALID));
        verify(users, never()).updatePassword(any(), anyString(), any());
        verify(refreshTokens, never()).revokeAllForUser(any());
    }

    @Test
    void change_refuses_the_same_password() {
        givenAccount(true);

        assertThatThrownBy(() -> service.change(USER_ID, "ancien-mdp-1", "ancien-mdp-1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(users, never()).updatePassword(any(), anyString(), any());
    }

    @Test
    void change_closes_the_other_sessions_and_opens_a_new_one() {
        givenAccount(true);
        var session = new TokenResponse("access", "refresh", 900, "DONOR", "ACTIVE");
        when(auth.issue(any(User.class))).thenReturn(session);

        TokenResponse result = service.change(USER_ID, "ancien-mdp-1", "nouveau-mdp-2");

        assertThat(result).isSameAs(session);
        var hash = ArgumentCaptor.forClass(String.class);
        verify(users).updatePassword(eq(USER_ID), hash.capture(), eq(NOW));
        assertThat(encoder.matches("nouveau-mdp-2", hash.getValue())).isTrue();
        verify(resetTokens).invalidateAllFor(USER_ID);
        verify(refreshTokens).revokeAllForUser(USER_ID);
    }
}
