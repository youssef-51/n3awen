package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QrTokenServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private static final Instant EXPIRES = Instant.parse("2026-12-05T10:15:00Z");

    private final QrTokenService tokens = new QrTokenService(SECRET);
    private final UUID reservation = UUID.randomUUID();

    @Test
    void a_token_starts_with_the_reservation_id_and_is_stable() {
        String token = tokens.issue(reservation, EXPIRES, "hash");

        assertThat(token).startsWith(reservation + ".");
        assertThat(tokens.issue(reservation, EXPIRES, "hash")).isEqualTo(token);
        assertThat(token).doesNotContain("hash");
    }

    @Test
    void the_token_checks_out_for_the_same_reservation_deadline_and_code() {
        String token = tokens.issue(reservation, EXPIRES, "hash");

        assertThat(tokens.verify(reservation, EXPIRES, "hash", token)).isTrue();
    }

    @Test
    void a_token_does_not_check_out_for_another_reservation_deadline_or_code() {
        String token = tokens.issue(reservation, EXPIRES, "hash");

        assertThat(tokens.verify(UUID.randomUUID(), EXPIRES, "hash", token)).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES.plusSeconds(1), "hash", token)).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES, "other-hash", token)).isFalse();
    }

    @Test
    void a_forged_truncated_or_missing_token_is_refused() {
        String token = tokens.issue(reservation, EXPIRES, "hash");
        String forged = new QrTokenService("fedcba9876543210fedcba9876543210").issue(reservation, EXPIRES, "hash");

        assertThat(tokens.verify(reservation, EXPIRES, "hash", forged)).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES, "hash", reservation + ".AAAA")).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES, "hash", token.substring(0, token.length() - 1))).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES, "hash", "")).isFalse();
        assertThat(tokens.verify(reservation, EXPIRES, "hash", null)).isFalse();
    }

    @Test
    void a_missing_or_short_secret_stops_the_application_at_startup() {
        assertThatThrownBy(() -> new QrTokenService("")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new QrTokenService(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new QrTokenService("trop-court")).isInstanceOf(IllegalStateException.class);
    }
}
