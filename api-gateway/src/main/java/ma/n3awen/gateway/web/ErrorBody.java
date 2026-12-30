package ma.n3awen.gateway.web;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Réponse d'erreur de la gateway, au même format que core-service (ErrorResponse : timestamp, status, code,
 * message, path, details) : le frontend lit {@code code} de la même façon quel que soit le service qui refuse.
 */
public final class ErrorBody {

    private ErrorBody() {
    }

    /** @param detailsJson objet JSON déjà formé pour le champ details, ou null */
    public static Mono<Void> write(ServerWebExchange exchange, int status, String code, String message,
                                   String detailsJson) {
        String json = "{\"timestamp\":\"" + Instant.now() + "\",\"status\":" + status + ",\"code\":\"" + code
                + "\",\"message\":\"" + escape(message) + "\",\"path\":\""
                + escape(exchange.getRequest().getPath().value()) + "\""
                + (detailsJson == null ? "" : ",\"details\":" + detailsJson) + "}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatusCode.valueOf(status));
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().setContentLength(bytes.length);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\p{Cntrl}", " ");
    }
}
