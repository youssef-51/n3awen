package ma.n3awen.core.donation.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AllergensTest {

    @Test
    void codes_are_uppercased_and_deduplicated_in_the_order_received() {
        assertThat(Allergens.normalize(List.of("lait", "GLUTEN", "Lait", "gluten", "SOJA")))
                .containsExactly("LAIT", "GLUTEN", "SOJA");
    }

    @Test
    void no_list_stays_no_list_and_an_empty_list_stays_empty() {
        assertThat(Allergens.normalize(null)).isNull();
        assertThat(Allergens.normalize(List.of())).isEmpty();
    }

    @Test
    void the_proposed_allergens_are_the_fourteen_of_the_european_regulation_and_already_normalized() {
        assertThat(Allergens.COMMON).hasSize(14).doesNotHaveDuplicates();
        assertThat(Allergens.normalize(Allergens.COMMON)).isEqualTo(Allergens.COMMON);
        assertThat(Allergens.COMMON).allMatch(c -> c.matches("[A-Z0-9_]{1,50}"));
    }
}
