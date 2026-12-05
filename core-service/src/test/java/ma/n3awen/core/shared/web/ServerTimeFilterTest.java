package ma.n3awen.core.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ServerTimeFilterTest {

    private final Instant now = Instant.parse("2026-12-05T18:30:00.250Z");
    private final ServerTimeFilter filter = new ServerTimeFilter(Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void every_response_carries_the_server_time_in_milliseconds() throws Exception {
        var response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/reservations/1"), response, new MockFilterChain());

        assertThat(response.getHeader(ServerTimeFilter.HEADER)).isEqualTo(Long.toString(now.toEpochMilli()));
    }

    @Test
    void the_header_is_set_before_the_rest_of_the_chain_runs() throws Exception {
        var response = new MockHttpServletResponse();
        var seenInChain = new String[1];
        var chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {
            @Override
            protected void service(jakarta.servlet.http.HttpServletRequest req,
                                   jakarta.servlet.http.HttpServletResponse res) {
                seenInChain[0] = res.getHeader(ServerTimeFilter.HEADER);
            }
        });

        filter.doFilter(new MockHttpServletRequest("GET", "/api/me/donations"), response, chain);

        assertThat(seenInChain[0]).isEqualTo(Long.toString(now.toEpochMilli()));
    }
}
