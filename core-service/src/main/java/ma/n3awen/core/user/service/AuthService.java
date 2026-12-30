package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.LoginRequest;
import ma.n3awen.core.user.dto.TokenResponse;
import ma.n3awen.core.user.entity.RefreshToken;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-02 (N3W-13) : connexion JWT RS256 (15 min) + refresh token opaque roté (7 j). */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final N3awenProperties props;

    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = users.findByEmailIgnoreCase(req.email().trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        // Même erreur pour email inconnu et mauvais mot de passe : pas d'énumération de comptes.
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (!user.isEmailVerified()) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_CONFIRMED);
        }
        requireCanLogin(user);
        return issue(user);
    }

    @Transactional
    public TokenResponse refresh(String refreshToken) {
        RefreshToken stored = refreshTokens.findByTokenHash(TokenHasher.hash(refreshToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));
        if (stored.isRevoked()) {
            // Réutilisation d'un token déjà roté : on suspecte un vol et on coupe toutes les sessions.
            refreshTokens.revokeAllForUser(stored.getUserId());
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }
        if (stored.getExpiresAt().isBefore(clock.instant())) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }
        User user = users.findById(stored.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));
        requireCanLogin(user);
        stored.revoke();
        return issue(user);
    }

    /** Un compte suspendu ou banni reçoit 401 (US-05) ; les autres statuts non actifs gardent leur 403. */
    private static void requireCanLogin(User user) {
        switch (user.getStatus()) {
            case SUSPENDED -> throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
            case BANNED -> throw new BusinessException(ErrorCode.ACCOUNT_BANNED);
            default -> {
                if (!user.getStatus().canLogin()) {
                    throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
                }
            }
        }
    }

    @Transactional
    public void logout(String refreshToken) {
        refreshTokens.findByTokenHash(TokenHasher.hash(refreshToken)).ifPresent(RefreshToken::revoke);
    }

    /** Ouvre une session (access JWT + refresh token) : aussi utilisée par PasswordService après un changement de mot de passe. */
    TokenResponse issue(User user) {
        Instant now = clock.instant();
        Duration accessTtl = props.jwt().accessTokenTtl();
        Duration refreshTtl = props.jwt().refreshTokenTtl();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("n3awen-core")
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(accessTtl))
                .claim("role", user.getType().name())
                .claim("status", user.getStatus().name())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("n3awen-key-1").build();
        String access = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        String refresh = TokenHasher.newToken();
        refreshTokens.save(new RefreshToken(UUID.randomUUID(), user.getId(),
                TokenHasher.hash(refresh), now.plus(refreshTtl), now));
        return new TokenResponse(access, refresh, accessTtl.toSeconds(),
                user.getType().name(), user.getStatus().name());
    }
}
