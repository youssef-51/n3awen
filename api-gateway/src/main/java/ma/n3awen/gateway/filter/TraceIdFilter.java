package ma.n3awen.gateway.filter;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Crée le traceId de la requête s'il n'existe pas (N3W-53, CDC 16.6) et le transmet aux services.
 *
 * <p>Le traceId voyage dans l'en-tête W3C {@code traceparent}, que core-service et notification-service
 * (Micrometer Tracing) reprennent : leurs logs portent alors le même identifiant que celui de la gateway. Un
 * {@code traceparent} fourni par le client est gardé s'il est bien formé, remplacé sinon (rien d'autre n'entre
 * dans les logs). La réponse renvoie le traceId dans {@code X-Trace-Id} : c'est l'identifiant à chercher dans les
 * logs pour suivre une requête. Une ligne de log par requête termine le travail.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class TraceIdFilter implements WebFilter {

    public static final String TRACEPARENT = "traceparent";
    public static final String RESPONSE_HEADER = "X-Trace-Id";
    private static final Pattern VALID = Pattern.compile("^00-([0-9a-f]{32})-([0-9a-f]{16})-[0-9a-f]{2}$");
    private static final String ZERO_TRACE = "0".repeat(32);
    private static final Logger log = LoggerFactory.getLogger(TraceIdFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String traceId = traceIdOf(request.getHeaders().getFirst(TRACEPARENT));
        ServerHttpRequest forwarded = request;
        if (traceId == null) {
            traceId = newId(32);
            String traceparent = "00-" + traceId + "-" + newId(16) + "-01";
            forwarded = request.mutate().headers(h -> h.set(TRACEPARENT, traceparent)).build();
        }
        exchange.getResponse().getHeaders().set(RESPONSE_HEADER, traceId);

        long start = System.nanoTime();
        String id = traceId;
        String path = request.getPath().value();
        return chain.filter(exchange.mutate().request(forwarded).build())
                .doFinally(signal -> {
                    if (!path.startsWith("/actuator")) {
                        log.info("{} {} -> {} ({} ms) traceId={}", request.getMethod(), path,
                                exchange.getResponse().getStatusCode() == null ? "?"
                                        : exchange.getResponse().getStatusCode().value(),
                                (System.nanoTime() - start) / 1_000_000, id);
                    }
                });
    }

    /** Le traceId d'un en-tête traceparent bien formé, sinon null. */
    static String traceIdOf(String traceparent) {
        if (traceparent == null) {
            return null;
        }
        Matcher matcher = VALID.matcher(traceparent);
        if (!matcher.matches() || ZERO_TRACE.equals(matcher.group(1))) {
            return null;
        }
        return matcher.group(1);
    }

    private static String newId(int length) {
        String hex = UUID.randomUUID().toString().replace("-", "");
        return hex.substring(0, length);
    }
}
