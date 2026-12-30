package ma.n3awen.core.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    /** 12:00:20 UTC : il reste 40 secondes dans la minute en cours. */
    private static final Instant NOW = Instant.parse("2026-12-05T12:00:20Z");

    /** Compteur en mémoire : même contrat que Redis, sans serveur. */
    static class MemoryCounter implements RateLimitCounter {
        final Map<String, Long> counts = new HashMap<>();

        @Override
        public long increment(String key, Duration window) {
            return counts.merge(key, 1L, Long::sum);
        }
    }

    private final MemoryCounter counter = new MemoryCounter();

    private RateLimitFilter filter(boolean trustForwarded, Instant now) {
        return new RateLimitFilter(new RateLimitProperties(true, 60, 5, trustForwarded), counter,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private MockHttpServletResponse call(RateLimitFilter filter, String method, String path, String ip)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void the_sixth_login_attempt_in_a_minute_is_refused_with_429_and_retry_after() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 5; i++) {
            assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        }

        var sixth = call(filter, "POST", "/api/auth/login", "10.0.0.1");

        assertThat(sixth.getStatus()).isEqualTo(429);
        assertThat(sixth.getHeader("Retry-After")).isEqualTo("40");
        assertThat(sixth.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("\"code\":\"RATE_LIMITED\"", "\"status\":429", "\"path\":\"/api/auth/login\"",
                        "\"retryAfterSeconds\":40");
    }

    @Test
    void resending_the_confirmation_email_shares_the_strict_login_limit() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 5; i++) {
            assertThat(call(filter, "POST", "/api/auth/resend-confirmation", "10.0.0.1").getStatus()).isEqualTo(200);
        }

        assertThat(call(filter, "POST", "/api/auth/resend-confirmation", "10.0.0.1").getStatus()).isEqualTo(429);
    }

    @Test
    void the_sixty_first_api_request_in_a_minute_is_refused() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 60; i++) {
            assertThat(call(filter, "GET", "/api/donations", "10.0.0.1").getStatus()).isEqualTo(200);
        }

        assertThat(call(filter, "GET", "/api/donations", "10.0.0.1").getStatus()).isEqualTo(429);
    }

    @Test
    void the_limit_is_per_ip() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 6; i++) {
            call(filter, "POST", "/api/auth/login", "10.0.0.1");
        }

        assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(429);
        assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.2").getStatus()).isEqualTo(200);
    }

    @Test
    void the_counter_starts_again_in_the_next_minute() throws Exception {
        for (int i = 0; i < 6; i++) {
            call(filter(false, NOW), "POST", "/api/auth/login", "10.0.0.1");
        }
        assertThat(call(filter(false, NOW), "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(429);

        var later = call(filter(false, NOW.plusSeconds(60)), "POST", "/api/auth/login", "10.0.0.1");

        assertThat(later.getStatus()).isEqualTo(200);
    }

    @Test
    void only_login_posts_count_in_the_login_bucket() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 10; i++) {
            call(filter, "GET", "/api/auth/login", "10.0.0.1");
            call(filter, "POST", "/api/auth/register", "10.0.0.1");
        }

        assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    void photos_preflights_and_non_api_paths_are_not_limited() throws Exception {
        var filter = filter(false, NOW);
        for (int i = 0; i < 100; i++) {
            assertThat(call(filter, "GET", "/api/photos/donations/a.jpg", "10.0.0.1").getStatus()).isEqualTo(200);
            assertThat(call(filter, "OPTIONS", "/api/donations", "10.0.0.1").getStatus()).isEqualTo(200);
            assertThat(call(filter, "GET", "/actuator/health", "10.0.0.1").getStatus()).isEqualTo(200);
            assertThat(call(filter, "GET", "/.well-known/jwks.json", "10.0.0.1").getStatus()).isEqualTo(200);
        }
        assertThat(counter.counts).isEmpty();
    }

    @Test
    void the_forwarded_header_is_ignored_unless_trusted() throws Exception {
        var untrusting = filter(false, NOW);
        for (int i = 0; i < 6; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRequestURI("/api/auth/login");
            request.setRemoteAddr("172.18.0.5");
            request.addHeader("X-Forwarded-For", "203.0.113." + i); // un client qui change d'IP à chaque essai
            untrusting.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        }

        assertThat(call(untrusting, "POST", "/api/auth/login", "172.18.0.5").getStatus()).isEqualTo(429);
    }

    @Test
    void behind_a_trusted_proxy_the_last_forwarded_address_identifies_the_client() throws Exception {
        var filter = filter(true, NOW);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/donations");
        request.addHeader("X-Forwarded-For", "6.6.6.6, 198.51.100.7"); // 6.6.6.6 : valeur choisie par le client

        assertThat(filter.clientIp(request)).isEqualTo("198.51.100.7");
    }

    @Test
    void a_broken_counter_lets_the_request_through() throws Exception {
        RateLimitCounter broken = (key, window) -> {
            throw new IllegalStateException("Redis est arrêté");
        };
        var filter = new RateLimitFilter(new RateLimitProperties(true, 60, 5, false), broken,
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    void nothing_is_limited_when_disabled() throws Exception {
        var filter = new RateLimitFilter(new RateLimitProperties(false, 1, 1, false), counter,
                Clock.fixed(NOW, ZoneOffset.UTC));
        for (int i = 0; i < 5; i++) {
            assertThat(call(filter, "POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        }
    }
}
