package ma.n3awen.core.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

class CorsConfigTest {

    private CorsConfiguration forApi(List<String> origins) {
        var source = new CorsConfig().corsConfigurationSource(new CorsProperties(origins));
        return source.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/donations"));
    }

    @Test
    void only_the_listed_origins_are_allowed() {
        CorsConfiguration cors = forApi(List.of("https://n3awen.ma", " http://localhost:5173 "));

        assertThat(cors.checkOrigin("https://n3awen.ma")).isEqualTo("https://n3awen.ma");
        assertThat(cors.checkOrigin("http://localhost:5173")).isEqualTo("http://localhost:5173");
        assertThat(cors.checkOrigin("https://evil.example")).isNull();
        assertThat(cors.checkOrigin("https://n3awen.ma.evil.example")).isNull();
    }

    @Test
    void no_wildcard_and_no_credentials() {
        CorsConfiguration cors = forApi(List.of("https://n3awen.ma"));

        assertThat(cors.getAllowedOrigins()).doesNotContain("*");
        assertThat(cors.getAllowCredentials()).isFalse();
    }

    @Test
    void without_configured_origins_every_origin_is_refused() {
        assertThat(forApi(null).checkOrigin("https://n3awen.ma")).isNull();
    }

    @Test
    void the_headers_the_frontend_sends_are_allowed() {
        CorsConfiguration cors = forApi(List.of("https://n3awen.ma"));

        assertThat(cors.checkHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"))).isNotNull();
        assertThat(cors.checkHeaders(List.of("X-Custom-Evil"))).isNull();
        assertThat(cors.checkHttpMethod(org.springframework.http.HttpMethod.PATCH)).isNotNull();
    }
}
