package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DistanceFormatterTest {

    @Test
    void under_one_kilometre_meters_are_rounded_to_ten() {
        assertThat(DistanceFormatter.format(800)).isEqualTo("800 m");
        assertThat(DistanceFormatter.format(834)).isEqualTo("830 m");
        assertThat(DistanceFormatter.format(556)).isEqualTo("560 m");
    }

    @Test
    void a_very_short_distance_is_never_zero() {
        assertThat(DistanceFormatter.format(0)).isEqualTo("10 m");
        assertThat(DistanceFormatter.format(3)).isEqualTo("10 m");
    }

    @Test
    void from_one_kilometre_it_uses_kilometres_with_a_french_decimal_comma() {
        assertThat(DistanceFormatter.format(1000)).isEqualTo("1 km");
        assertThat(DistanceFormatter.format(1234)).isEqualTo("1,2 km");
        assertThat(DistanceFormatter.format(4915)).isEqualTo("4,9 km");
        assertThat(DistanceFormatter.format(5000)).isEqualTo("5 km");
    }

    @Test
    void a_distance_that_rounds_up_to_one_kilometre_is_shown_in_kilometres() {
        assertThat(DistanceFormatter.format(997)).isEqualTo("1 km");
    }
}
