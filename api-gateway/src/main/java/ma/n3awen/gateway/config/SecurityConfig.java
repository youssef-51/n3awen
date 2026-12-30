package ma.n3awen.gateway.config;

import java.time.Duration;
import java.util.List;
import ma.n3awen.gateway.web.ErrorBody;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtGrantedAuthoritiesConverterAdapter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * Qui peut passer (N3W-53, CDC sections 8 et 9) :
 * <ul>
 *   <li>public : /api/auth/**, /api/public/**, la clé publique JWT, les photos (GET), /ws/** (le jeton est
 *       vérifié par notification-service à la trame STOMP CONNECT), l'état de santé ;</li>
 *   <li>/api/admin/** : JWT avec le rôle ADMIN (403 sinon) ;</li>
 *   <li>tout le reste de /api/** : JWT valide (401 sinon).</li>
 * </ul>
 * Le JWT (RS256) est vérifié avec la clé publique de core-service (JWKS). Le rôle est la claim "role".
 * Les refus ont le format ErrorResponse du reste de l'API.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, CorsConfigurationSource cors) {
        ServerAuthenticationEntryPoint unauthorized = (exchange, e) -> ErrorBody.write(exchange, 401,
                "INVALID_TOKEN", "Connexion requise : jeton manquant, invalide ou expiré", null);
        ServerAccessDeniedHandler forbidden = (exchange, e) -> ErrorBody.write(exchange, 403,
                "FORBIDDEN", "Accès refusé : votre rôle ne permet pas cette action", null);

        http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .cors(spec -> spec.configurationSource(cors))
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers("/ws/**", "/api/auth/**", "/api/public/**", "/.well-known/jwks.json",
                                "/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/photos/*/*").permitAll()
                        .pathMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyExchange().authenticated())
                .exceptionHandling(spec -> spec.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter())));
        return http.build();
    }

    /** La claim "role" (DONOR, ASSOCIATION, ADMIN) devient l'autorité ROLE_xxx, comme dans core-service. */
    private static ReactiveJwtAuthenticationConverter roleConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        ReactiveJwtAuthenticationConverter converter = new ReactiveJwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new ReactiveJwtGrantedAuthoritiesConverterAdapter(authorities));
        return converter;
    }

    /** CORS limité à l'URL du frontend ; pas de cookies (le jeton voyage dans Authorization). */
    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties props) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(props.allowedOrigins() == null ? List.of()
                : props.allowedOrigins().stream().map(String::trim).filter(o -> !o.isEmpty()).toList());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "Accept-Language",
                "Idempotency-Key"));
        cors.setExposedHeaders(List.of("X-Server-Time", "X-Trace-Id", "Retry-After"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }
}
