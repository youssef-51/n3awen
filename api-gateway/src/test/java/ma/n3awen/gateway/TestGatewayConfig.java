package ma.n3awen.gateway;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import ma.n3awen.gateway.ratelimit.RateLimitCounter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;

/**
 * Remplace, pour les tests de routes, ce qui demande un autre serveur : la clé publique de core-service
 * (jetons "admin-token" et "donor-token") et Redis (compteurs en mémoire).
 */
@Configuration
class TestGatewayConfig {

    static final Map<String, Long> COUNTS = new ConcurrentHashMap<>();

    @Bean
    @Primary
    ReactiveJwtDecoder testJwtDecoder() {
        return token -> switch (token) {
            case "admin-token" -> Mono.just(jwt(token, "admin-1", "ADMIN"));
            case "donor-token" -> Mono.just(jwt(token, "donor-1", "DONOR"));
            default -> Mono.error(new BadJwtException("jeton invalide"));
        };
    }

    @Bean
    @Primary
    RateLimitCounter testCounter() {
        return (key, window) -> Mono.fromSupplier(() -> COUNTS.merge(key, 1L, Long::sum));
    }

    private static Jwt jwt(String token, String subject, String role) {
        return Jwt.withTokenValue(token).header("alg", "none").subject(subject).claim("role", role)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plus(Duration.ofHours(1))).build();
    }
}
