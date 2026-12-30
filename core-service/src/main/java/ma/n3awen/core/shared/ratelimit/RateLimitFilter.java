package ma.n3awen.core.shared.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite le débit par adresse IP (N3W-54) : {@code loginPerMinute} connexions et {@code apiPerMinute} requêtes
 * par minute. Au-delà : 429 RATE_LIMITED au format ErrorResponse, avec l'en-tête Retry-After (secondes).
 *
 * <p>Fenêtre fixe d'une minute (les clés Redis portent le numéro de minute). Exécuté avant Spring Security : un
 * flot de requêtes sans jeton est refusé avant tout travail. Si Redis ne répond pas, la requête passe (on préfère
 * un service sans limite à un service coupé) et l'incident est journalisé.
 *
 * <p>Hors périmètre : les pré-vérifications CORS (OPTIONS), /actuator, la clé publique JWKS, la documentation, et
 * les photos (GET /api/photos : une liste de dons en charge plusieurs d'un coup).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    static final String CODE = "RATE_LIMITED";
    static final String LOGIN_PATH = "/api/auth/login";
    /** Envoient un vrai email ou vérifient un mot de passe : même compteur strict que la connexion. */
    static final java.util.Set<String> STRICT_PATHS = java.util.Set.of(LOGIN_PATH, "/api/auth/resend-confirmation",
            "/api/auth/forgot-password", "/api/auth/reset-password", "/api/users/me/password");
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimitProperties props;
    private final RateLimitCounter counter;
    private final Clock clock;

    public RateLimitFilter(RateLimitProperties props, RateLimitCounter counter, Clock clock) {
        this.props = props;
        this.counter = counter;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!props.enabled()) {
            return true;
        }
        String path = request.getRequestURI();
        if (!path.startsWith("/api/") || "OPTIONS".equals(request.getMethod())) {
            return true;
        }
        return "GET".equals(request.getMethod()) && path.startsWith("/api/photos/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = clientIp(request);
        long nowSeconds = clock.instant().getEpochSecond();
        long minute = nowSeconds / 60;
        long retryAfter = 60 - (nowSeconds % 60);
        try {
            if (isLogin(request) && counter.increment("rl:login:" + ip + ":" + minute, WINDOW) > props.loginPerMinute()) {
                reject(request, response, retryAfter, "Trop de tentatives de connexion. Réessayez dans " + retryAfter + " s.");
                return;
            }
            if (counter.increment("rl:api:" + ip + ":" + minute, WINDOW) > props.apiPerMinute()) {
                reject(request, response, retryAfter, "Trop de requêtes. Réessayez dans " + retryAfter + " s.");
                return;
            }
        } catch (RuntimeException e) {
            log.warn("Limite de débit ignorée : compteur indisponible ({})", e.toString());
        }
        chain.doFilter(request, response);
    }

    private static boolean isLogin(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "POST".equals(request.getMethod()) && STRICT_PATHS.contains(path);
    }

    /**
     * IP du client. Derrière Caddy, X-Forwarded-For est réécrit par le proxy : on prend la dernière valeur (celle
     * que le proxy le plus proche a ajoutée), jamais la première, que le client peut choisir.
     */
    String clientIp(HttpServletRequest request) {
        if (props.trustForwardedHeader()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                return parts[parts.length - 1].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, long retryAfter, String message)
            throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retryAfter));
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = "{\"timestamp\":\"" + Instant.now(clock) + "\",\"status\":429,\"code\":\"" + CODE
                + "\",\"message\":\"" + escape(message) + "\",\"path\":\"" + escape(request.getRequestURI())
                + "\",\"details\":{\"retryAfterSeconds\":" + retryAfter + "}}";
        response.getWriter().write(body);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\p{Cntrl}", " ");
    }
}
