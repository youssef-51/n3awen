package ma.n3awen.core.gamification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PointsCalculatorTest {

    @Test
    void the_demo_example_gives_50_points_to_the_donor_and_25_to_the_association() {
        assertThat(PointsCalculator.donorPoints(new BigDecimal("5"))).isEqualTo(50);
        assertThat(PointsCalculator.associationPoints(new BigDecimal("5"))).isEqualTo(25);
    }

    @Test
    void the_donor_gets_weight_times_10_and_the_association_weight_times_5() {
        assertThat(PointsCalculator.donorPoints(new BigDecimal("12.0"))).isEqualTo(120);
        assertThat(PointsCalculator.associationPoints(new BigDecimal("12.0"))).isEqualTo(60);
    }

    @Test
    void a_half_point_is_rounded_up() {
        assertThat(PointsCalculator.associationPoints(new BigDecimal("12.5"))).isEqualTo(63); // 62,5
        assertThat(PointsCalculator.associationPoints(new BigDecimal("0.3"))).isEqualTo(2);   // 1,5
        assertThat(PointsCalculator.donorPoints(new BigDecimal("0.25"))).isEqualTo(3);        // 2,5
    }

    @Test
    void a_fraction_below_half_a_point_is_rounded_down() {
        assertThat(PointsCalculator.donorPoints(new BigDecimal("2.34"))).isEqualTo(23);       // 23,4
        assertThat(PointsCalculator.associationPoints(new BigDecimal("0.08"))).isZero();      // 0,4
    }

    @Test
    void a_very_light_donation_can_give_no_points() {
        assertThat(PointsCalculator.donorPoints(new BigDecimal("0.04"))).isZero();
        assertThat(PointsCalculator.associationPoints(new BigDecimal("0.04"))).isZero();
    }

    @Test
    void the_scale_of_the_weight_does_not_change_the_result() {
        assertThat(PointsCalculator.donorPoints(new BigDecimal("5.00"))).isEqualTo(50);
        assertThat(PointsCalculator.donorPoints(new BigDecimal("5"))).isEqualTo(50);
    }
}
