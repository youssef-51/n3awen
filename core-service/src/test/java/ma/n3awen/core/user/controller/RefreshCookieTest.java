package ma.n3awen.core.user.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import ma.n3awen.core.user.dto.AccessTokenResponse;
import ma.n3awen.core.user.dto.TokenResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

class RefreshCookieTest {

    private final RefreshCookie secure = new RefreshCookie(true, Duration.ofDays(7));
    private final RefreshCookie local = new RefreshCookie(false, Duration.ofDays(7));

    @Test
    void cookie_is_httponly_strict_and_scoped_to_auth_endpoints() {
        ResponseCookie cookie = secure.create("opaque-token");

        assertThat(cookie.getName()).isEqualTo("n3awen_refresh");
        assertThat(cookie.getValue()).isEqualTo("opaque-token");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Strict");
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    void secure_flag_can_be_disabled_for_local_http() {
        assertThat(local.create("t").isSecure()).isFalse();
        assertThat(local.create("t").isHttpOnly()).isTrue();
    }

    @Test
    void clear_expires_the_cookie_immediately() {
        ResponseCookie cleared = secure.clear();

        assertThat(cleared.getValue()).isEmpty();
        assertThat(cleared.getMaxAge()).isEqualTo(Duration.ZERO);
        assertThat(cleared.getPath()).isEqualTo("/api/auth");
    }

    @Test
    void session_response_keeps_the_refresh_token_out_of_the_body() {
        var response = local.session(new TokenResponse("jwt", "secret-refresh", 900, "DONOR", "ACTIVE"));

        AccessTokenResponse body = response.getBody();
        assertThat(body).isEqualTo(new AccessTokenResponse("jwt", 900, "DONOR", "ACTIVE"));
        assertThat(body.toString()).doesNotContain("secret-refresh");
        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
                .contains("n3awen_refresh=secret-refresh")
                .contains("HttpOnly")
                .contains("SameSite=Strict");
    }
}
