package ma.n3awen.gateway.filter;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import ma.n3awen.gateway.ratelimit.RateLimitCounter;
import ma.n3awen.gateway.ratelimit.RateLimitProperties;
import ma.n3awen.gateway.web.ErrorBody;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Limite le débit par IP : {@code loginPerMinute} connexions et {@code apiPerMinute} requêtes par minute.
 * Au-delà : 429 RATE_LIMITED au format ErrorResponse, avec l'en-tête Retry-After (secondes).
 *
 * <p>Fenêtre fixe d'une minute (les clés Redis portent le numéro de minute). Exécuté avant la sécurité : un flot
 * de requêtes sans jeton est refusé avant tout travail. Si Redis ne répond pas, la requête passe (on préfère une
 * gateway sans limite à une gateway coupée) et l'incident est journalisé.
 *
 * <p>Hors périmètre : les pré-vérifications CORS (OPTIONS), tout ce qui n'est pas /api (WebSocket, actuator,
 * JWKS), et les photos (GET /api/photos : une liste de dons en charge plusieurs d'un coup).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter implements WebFilter {

    static final String CODE = "RATE_LIMITED";
    static final String LOGIN_PATH = "/api/auth/login";
    /** Envoient un vrai email ou vérifient un mot de passe : même compteur strict que la connexion. */
    static final java.util.Set<String> STRICT_PATHS = java.util.Set.of(LOGIN_PATH, "/api/auth/resend-confirmation",
            "/api/auth/forgot-password", "/api/auth/reset-password", "/api/users/me/password");
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private enum Verdict { ALLOWED, LOGIN_EXCEEDED, API_EXCEEDED }

    private final RateLimitProperties props;
    private final RateLimitCounter counter;
    private final Clock clock;

    public RateLimitFilter(RateLimitProperties props, RateLimitCounter counter, Clock clock) {
        this.props = props;
        this.counter = counter;
        this.clock = clock;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (!props.enabled() || skip(request)) {
            return chain.filter(exchange);
        }
        String ip = clientIp(request);
        long nowSeconds = clock.instant().getEpochSecond();
        long minute = nowSeconds / 60;
        long retryAfter = 60 - (nowSeconds % 60);

        Mono<Verdict> verdict = isLogin(request)
                ? counter.increment("gw:login:" + ip + ":" + minute, WINDOW)
                        .flatMap(count -> count > props.loginPerMinute()
                                ? Mono.just(Verdict.LOGIN_EXCEEDED)
                                : apiVerdict(ip, minute))
                : apiVerdict(ip, minute);

        return verdict
                .onErrorResume(e -> {
                    log.warn("Limite de débit ignorée : compteur indisponible ({})", e.toString());
                    return Mono.just(Verdict.ALLOWED);
                })
                .flatMap(v -> switch (v) {
                    case ALLOWED -> chain.filter(exchange);
                    case LOGIN_EXCEEDED -> reject(exchange, retryAfter,
                            "Trop de tentatives de connexion. Réessayez dans " + retryAfter + " s.");
                    case API_EXCEEDED -> reject(exchange, retryAfter,
                            "Trop de requêtes. Réessayez dans " + retryAfter + " s.");
                });
    }

    private Mono<Verdict> apiVerdict(String ip, long minute) {
        return counter.increment("gw:api:" + ip + ":" + minute, WINDOW)
                .map(count -> count > props.apiPerMinute() ? Verdict.API_EXCEEDED : Verdict.ALLOWED);
    }

    private static boolean skip(ServerHttpRequest request) {
        String path = request.getPath().value();
        if (!path.startsWith("/api/") || HttpMethod.OPTIONS.equals(request.getMethod())) {
            return true;
        }
        return HttpMethod.GET.equals(request.getMethod()) && path.startsWith("/api/photos/");
    }

    private static boolean isLogin(ServerHttpRequest request) {
        String path = request.getPath().value();
        return HttpMethod.POST.equals(request.getMethod()) && STRICT_PATHS.contains(path);
    }

    /**
     * IP du client. Derrière Caddy, X-Forwarded-For est réécrit par le proxy : on prend la dernière valeur (celle
     * que le proxy le plus proche a ajoutée), jamais la première, que le client peut choisir.
     */
    String clientIp(ServerHttpRequest request) {
        if (props.trustForwardedHeader()) {
            String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        InetSocketAddress remote = request.getRemoteAddress();
        return remote == null || remote.getAddress() == null ? "inconnue" : remote.getAddress().getHostAddress();
    }

    private static Mono<Void> reject(ServerWebExchange exchange, long retryAfter, String message) {
        exchange.getResponse().getHeaders().set("Retry-After", Long.toString(retryAfter));
        return ErrorBody.write(exchange, 429, CODE, message, "{\"retryAfterSeconds\":" + retryAfter + "}");
    }
}
