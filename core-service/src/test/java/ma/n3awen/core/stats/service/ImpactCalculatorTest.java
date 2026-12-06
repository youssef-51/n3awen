package ma.n3awen.core.stats.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import ma.n3awen.core.shared.config.N3awenProperties;
import org.junit.jupiter.api.Test;

class ImpactCalculatorTest {

    private static ImpactCalculator calculator(String mealsPerKg, String co2PerKg) {
        return new ImpactCalculator(new N3awenProperties(null, null, null, null,
                new N3awenProperties.Impact(new BigDecimal(mealsPerKg), new BigDecimal(co2PerKg)), null, null));
    }

    @Test
    void the_demo_example_gives_10_meals_and_12_point_5_kg_of_co2_for_5_kg() {
        var impact = calculator("2", "2.5");

        assertThat(impact.meals(new BigDecimal("5"))).isEqualTo(10);
        assertThat(impact.co2Kg(new BigDecimal("5"))).isEqualByComparingTo("12.5");
    }

    @Test
    void zero_kg_gives_zero() {
        var impact = calculator("2", "2.5");

        assertThat(impact.meals(BigDecimal.ZERO)).isZero();
        assertThat(impact.co2Kg(BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test
    void meals_round_half_up_and_co2_keeps_one_decimal() {
        var impact = calculator("2", "2.5");

        assertThat(impact.meals(new BigDecimal("0.25"))).as("0,5 repas -> 1").isEqualTo(1);
        assertThat(impact.meals(new BigDecimal("0.24"))).as("0,48 repas -> 0").isZero();
        assertThat(impact.co2Kg(new BigDecimal("0.25"))).isEqualByComparingTo("0.6"); // 0,625
        assertThat(impact.co2Kg(new BigDecimal("0.25")).scale()).isEqualTo(1);
    }

    @Test
    void the_coefficients_are_configurable() {
        var impact = calculator("3", "1.2");

        assertThat(impact.meals(new BigDecimal("10"))).isEqualTo(30);
        assertThat(impact.co2Kg(new BigDecimal("10"))).isEqualByComparingTo("12.0");
    }
}
