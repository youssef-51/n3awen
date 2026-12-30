package ma.n3awen.gateway.filter;

import java.util.List;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Seule la gateway décide de l'identité transmise aux services (N3W-53) : elle supprime tout en-tête
 * {@code X-User-*} envoyé par le client (sinon n'importe qui pourrait se faire passer pour un administrateur),
 * puis ajoute {@code X-User-Id} et {@code X-User-Role} d'après le JWT qu'elle vient de vérifier.
 * Les services vérifient aussi le JWT eux-mêmes : ces en-têtes sont une commodité, jamais la seule preuve.
 */
@Component
public class UserHeadersFilter implements GlobalFilter, Ordered {

    static final String PREFIX = "X-User-";
    static final String USER_ID = "X-User-Id";
    static final String USER_ROLE = "X-User-Role";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(context -> context.getAuthentication())
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getPrincipal)
                .filter(Jwt.class::isInstance)
                .map(Jwt.class::cast)
                .map(jwt -> forward(exchange, jwt))
                .defaultIfEmpty(forward(exchange, null))
                .flatMap(chain::filter);
    }

    private static ServerWebExchange forward(ServerWebExchange exchange, Jwt jwt) {
        ServerHttpRequest request = exchange.getRequest().mutate().headers(headers -> {
            // Spring Framework 7 : HttpHeaders n'est plus une Map, on parcourt une copie des noms.
            for (String name : List.copyOf(headers.headerNames())) {
                if (name.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
                    headers.remove(name);
                }
            }
            if (jwt != null) {
                headers.set(USER_ID, jwt.getSubject());
                String role = jwt.getClaimAsString("role");
                if (role != null) {
                    headers.set(USER_ROLE, role);
                }
            }
        }).build();
        return exchange.mutate().request(request).build();
    }

    /** Après la sécurité et avant le routage vers le service. */
    @Override
    public int getOrder() {
        return -1;
    }
}
