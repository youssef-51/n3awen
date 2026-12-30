package ma.n3awen.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Tests des routes de la gateway (N3W-53) : une vraie gateway démarre sur un port libre et route vers un faux
 * service (serveur HTTP du JDK) qui note les requêtes reçues. Limites du test : 5 requêtes par minute, 2 connexions.
 */
class GatewayRoutesTest {

    private static final List<Headers> received = new CopyOnWriteArrayList<>();
    private static final List<String> receivedPaths = new CopyOnWriteArrayList<>();
    private static HttpServer downstream;
    private static ConfigurableApplicationContext gateway;
    private static String base;
    private static final HttpClient http = HttpClient.newHttpClient();

    @BeforeAll
    static void start() throws Exception {
        downstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        downstream.createContext("/", exchange -> {
            received.add(exchange.getRequestHeaders());
            receivedPaths.add(exchange.getRequestURI().getPath());
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        downstream.start();
        String service = "http://127.0.0.1:" + downstream.getAddress().getPort();

        gateway = new SpringApplicationBuilder(GatewayApplication.class)
                .web(WebApplicationType.REACTIVE)
                .run("--server.port=0",
                        "--CORE_URL=" + service,
                        "--NOTIFICATION_URL=" + service,
                        "--n3awen.rate-limit.enabled=true",
                        "--n3awen.rate-limit.api-per-minute=5",
                        "--n3awen.rate-limit.login-per-minute=2",
                        "--n3awen.rate-limit.trust-forwarded-header=false",
                        "--management.endpoint.health.probes.enabled=false");
        base = "http://127.0.0.1:" + gateway.getEnvironment().getProperty("local.server.port");
    }

    @AfterAll
    static void stop() {
        if (gateway != null) {
            gateway.close();
        }
        if (downstream != null) {
            downstream.stop(0);
        }
    }

    @BeforeEach
    void reset() {
        TestGatewayConfig.COUNTS.clear();
        received.clear();
        receivedPaths.clear();
    }

    private HttpResponse<String> send(String method, String path, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    // ---------- 401, 403 ----------

    @Test
    void a_protected_route_without_token_is_refused_with_401_and_never_reaches_the_service() throws Exception {
        var response = send("GET", "/api/donations");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"INVALID_TOKEN\"", "\"status\":401",
                "\"path\":\"/api/donations\"");
        assertThat(received).isEmpty();
    }

    @Test
    void an_invalid_token_is_refused_with_401() throws Exception {
        var response = send("GET", "/api/donations", "Authorization", bearer("n-importe-quoi"));

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(received).isEmpty();
    }

    @Test
    void a_donor_cannot_reach_the_admin_routes() throws Exception {
        var response = send("GET", "/api/admin/users", "Authorization", bearer("donor-token"));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("\"code\":\"FORBIDDEN\"", "\"status\":403");
        assertThat(received).isEmpty();
    }

    @Test
    void an_admin_reaches_the_admin_routes() throws Exception {
        var response = send("GET", "/api/admin/users", "Authorization", bearer("admin-token"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(receivedPaths).containsExactly("/api/admin/users");
    }

    @Test
    void any_valid_token_reaches_the_other_api_routes() throws Exception {
        var response = send("GET", "/api/donations", "Authorization", bearer("donor-token"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(receivedPaths).containsExactly("/api/donations");
    }

    @Test
    void notifications_are_routed_and_need_a_token() throws Exception {
        assertThat(send("GET", "/api/notifications").statusCode()).isEqualTo(401);

        var response = send("GET", "/api/notifications", "Authorization", bearer("donor-token"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(receivedPaths).containsExactly("/api/notifications");
    }

    // ---------- routes publiques ----------

    @Test
    void auth_public_photos_and_jwks_routes_need_no_token() throws Exception {
        assertThat(send("POST", "/api/auth/login").statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/public/stats").statusCode()).isEqualTo(200);
        assertThat(send("GET", "/api/photos/donations/a.jpg").statusCode()).isEqualTo(200);
        assertThat(send("GET", "/.well-known/jwks.json").statusCode()).isEqualTo(200);

        assertThat(receivedPaths).containsExactly("/api/auth/login", "/api/public/stats",
                "/api/photos/donations/a.jpg", "/.well-known/jwks.json");
    }

    // ---------- en-têtes X-User-* ----------

    @Test
    void x_user_headers_come_from_the_verified_token_not_from_the_client() throws Exception {
        send("GET", "/api/donations", "Authorization", bearer("donor-token"),
                "X-User-Id", "admin-1", "X-User-Role", "ADMIN", "X-User-Autre", "x");

        Headers seen = received.get(0);
        assertThat(seen.getFirst("X-User-Id")).isEqualTo("donor-1");
        assertThat(seen.getFirst("X-User-Role")).isEqualTo("DONOR");
        assertThat(seen.getFirst("X-User-Autre")).isNull();
    }

    @Test
    void a_client_cannot_forge_x_user_headers_on_a_public_route() throws Exception {
        send("POST", "/api/auth/login", "X-User-Id", "admin-1", "X-User-Role", "ADMIN");

        Headers seen = received.get(0);
        assertThat(seen.getFirst("X-User-Id")).isNull();
        assertThat(seen.getFirst("X-User-Role")).isNull();
    }

    // ---------- traceId ----------

    @Test
    void a_trace_id_is_created_forwarded_and_returned_when_the_client_sends_none() throws Exception {
        var response = send("GET", "/api/public/stats");

        String traceparent = received.get(0).getFirst("traceparent");
        assertThat(traceparent).matches("00-[0-9a-f]{32}-[0-9a-f]{16}-01");
        String traceId = traceparent.split("-")[1];
        assertThat(response.headers().firstValue("X-Trace-Id")).hasValue(traceId);
    }

    @Test
    void a_valid_traceparent_from_the_client_is_kept() throws Exception {
        String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

        var response = send("GET", "/api/public/stats", "traceparent", traceparent);

        assertThat(received.get(0).getFirst("traceparent")).isEqualTo(traceparent);
        assertThat(response.headers().firstValue("X-Trace-Id")).hasValue("4bf92f3577b34da6a3ce929d0e0e4736");
    }

    @Test
    void a_malformed_traceparent_is_replaced() throws Exception {
        send("GET", "/api/public/stats", "traceparent", "faux log injecte");

        assertThat(received.get(0).getFirst("traceparent")).matches("00-[0-9a-f]{32}-[0-9a-f]{16}-01");
    }

    // ---------- 429 ----------

    @Test
    void the_third_login_attempt_in_a_minute_is_refused_with_429_and_retry_after() throws Exception {
        assertThat(send("POST", "/api/auth/login").statusCode()).isEqualTo(200);
        assertThat(send("POST", "/api/auth/login").statusCode()).isEqualTo(200);

        var third = send("POST", "/api/auth/login");

        assertThat(third.statusCode()).isEqualTo(429);
        assertThat(third.body()).contains("\"code\":\"RATE_LIMITED\"", "\"status\":429", "\"retryAfterSeconds\":");
        assertThat(Long.parseLong(third.headers().firstValue("Retry-After").orElseThrow()))
                .isBetween(1L, 60L);
        assertThat(received).hasSize(2);
    }

    @Test
    void the_sixth_api_request_in_a_minute_is_refused_with_429() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(send("GET", "/api/donations", "Authorization", bearer("donor-token")).statusCode())
                    .isEqualTo(200);
        }

        var sixth = send("GET", "/api/donations", "Authorization", bearer("donor-token"));

        assertThat(sixth.statusCode()).isEqualTo(429);
        assertThat(sixth.body()).contains("\"code\":\"RATE_LIMITED\"");
    }

    @Test
    void photos_and_non_api_routes_are_not_limited() throws Exception {
        for (int i = 0; i < 12; i++) {
            assertThat(send("GET", "/api/photos/donations/a.jpg").statusCode()).isEqualTo(200);
        }
        assertThat(TestGatewayConfig.COUNTS).isEmpty();
    }

    // ---------- CORS ----------

    @Test
    void the_allowed_frontend_origin_gets_cors_headers_and_the_service_never_sees_the_origin() throws Exception {
        var response = send("GET", "/api/donations", "Authorization", bearer("donor-token"),
                "Origin", "http://localhost:5173");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        assertThat(received.get(0).getFirst("Origin")).isNull();
    }

    @Test
    void a_preflight_from_the_frontend_is_accepted_without_token() throws Exception {
        var response = send("OPTIONS", "/api/donations", "Origin", "http://localhost:5173",
                "Access-Control-Request-Method", "POST", "Access-Control-Request-Headers", "authorization");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        assertThat(received).isEmpty();
    }

    @Test
    void a_preflight_from_another_site_is_refused() throws Exception {
        var response = send("OPTIONS", "/api/donations", "Origin", "https://evil.example",
                "Access-Control-Request-Method", "POST");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }
}
