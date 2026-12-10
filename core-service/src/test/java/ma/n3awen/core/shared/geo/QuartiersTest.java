package ma.n3awen.core.shared.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class QuartiersTest {

    @Test
    void the_five_pilot_quartiers_come_first() {
        assertThat(Quartiers.ALL.subList(0, 5))
                .containsExactly("Guéliz", "Médina", "Daoudiate", "Massira", "Sidi Youssef Ben Ali");
    }

    @Test
    void the_list_has_no_duplicate_even_ignoring_accents_and_case() {
        var seen = new HashSet<String>();
        for (String quartier : Quartiers.ALL) {
            assertThat(seen.add(Quartiers.canonical(quartier).orElseThrow())).as(quartier).isTrue();
        }
    }

    @Test
    void a_spelling_variant_gives_the_official_name() {
        assertThat(Quartiers.canonical("Guéliz")).contains("Guéliz");
        assertThat(Quartiers.canonical("gueliz")).contains("Guéliz");
        assertThat(Quartiers.canonical("  GUÉLIZ ")).contains("Guéliz");
        assertThat(Quartiers.canonical("medina")).contains("Médina");
        assertThat(Quartiers.canonical("SIDI  YOUSSEF-BEN ali")).contains("Sidi Youssef Ben Ali");
    }

    @Test
    void anything_else_is_unknown() {
        assertThat(Quartiers.canonical("Paris")).isEmpty();
        assertThat(Quartiers.canonical("Guéliz Nord")).isEmpty();
        assertThat(Quartiers.canonical("")).isEmpty();
        assertThat(Quartiers.canonical(null)).isEmpty();
    }
}
