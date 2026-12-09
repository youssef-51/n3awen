package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.LoginRequest;
import ma.n3awen.core.user.entity.RefreshToken;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

class AuthServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
    private final JwtEncoder encoder = mock(JwtEncoder.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);
    private final AuthService service = new AuthService(users, refreshTokens, passwordEncoder, encoder, clock,
            new N3awenProperties("http://localhost", new N3awenProperties.Jwt(Duration.ofMinutes(15), Duration.ofDays(7)),
                    null, null, null, null, null));

    private User user(boolean verified, AccountStatus status) {
        return new User(UUID.randomUUID(), UserType.DONOR, status, "Test", "a@b.ma", verified,
                passwordEncoder.encode("secret123"), "fr");
    }

    @Test
    void login_ok_issues_tokens() {
        User u = user(true, AccountStatus.ACTIVE);
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(u));
        Jwt jwt = Jwt.withTokenValue("jwt-value").header("alg", "RS256").subject("x").build();
        when(encoder.encode(any(JwtEncoderParameters.class))).thenReturn(jwt);

        var res = service.login(new LoginRequest("a@b.ma", "secret123"));

        assertThat(res.accessToken()).isEqualTo("jwt-value");
        assertThat(res.refreshToken()).isNotBlank();
        assertThat(res.expiresInSeconds()).isEqualTo(900);
        verify(refreshTokens).save(any(RefreshToken.class));
    }

    @Test
    void login_wrong_password_is_invalid_credentials() {
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(user(true, AccountStatus.ACTIVE)));
        assertThatThrownBy(() -> service.login(new LoginRequest("a@b.ma", "nope")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void login_unknown_email_is_invalid_credentials() {
        when(users.findByEmailIgnoreCase("x@b.ma")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login(new LoginRequest("x@b.ma", "secret123")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void login_unverified_email_is_refused() {
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(user(false, AccountStatus.ACTIVE)));
        assertThatThrownBy(() -> service.login(new LoginRequest("a@b.ma", "secret123")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.EMAIL_NOT_CONFIRMED));
    }

    @Test
    void login_banned_account_is_refused_with_401() {
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(user(true, AccountStatus.BANNED)));
        assertThatThrownBy(() -> service.login(new LoginRequest("a@b.ma", "secret123")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_BANNED);
                    assertThat(e.code().status().value()).isEqualTo(401);
                });
    }

    @Test
    void login_suspended_account_is_refused_with_401() {
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(user(true, AccountStatus.SUSPENDED)));
        assertThatThrownBy(() -> service.login(new LoginRequest("a@b.ma", "secret123")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
                    assertThat(e.code().status().value()).isEqualTo(401);
                });
    }

    @Test
    void login_rejected_account_keeps_its_403() {
        when(users.findByEmailIgnoreCase("a@b.ma")).thenReturn(Optional.of(user(true, AccountStatus.REJECTED)));
        assertThatThrownBy(() -> service.login(new LoginRequest("a@b.ma", "secret123")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }

    @Test
    void refresh_of_a_suspended_account_is_refused() {
        User u = user(true, AccountStatus.SUSPENDED);
        RefreshToken stored = new RefreshToken(UUID.randomUUID(), u.getId(), TokenHasher.hash("t"),
                clock.instant().plusSeconds(60), clock.instant());
        when(refreshTokens.findByTokenHash(TokenHasher.hash("t"))).thenReturn(Optional.of(stored));
        when(users.findById(u.getId())).thenReturn(Optional.of(u));

        assertThatThrownBy(() -> service.refresh("t"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_SUSPENDED));
    }

    @Test
    void refresh_with_revoked_token_revokes_all_sessions() {
        UUID uid = UUID.randomUUID();
        RefreshToken stored = new RefreshToken(UUID.randomUUID(), uid, TokenHasher.hash("t"),
                clock.instant().plusSeconds(60), clock.instant());
        stored.revoke();
        when(refreshTokens.findByTokenHash(TokenHasher.hash("t"))).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.refresh("t")).isInstanceOf(BusinessException.class);
        verify(refreshTokens).revokeAllForUser(uid);
    }
}
