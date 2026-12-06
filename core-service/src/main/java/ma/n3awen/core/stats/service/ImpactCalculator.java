package ma.n3awen.core.stats.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import ma.n3awen.core.shared.config.N3awenProperties;
import org.springframework.stereotype.Component;

/**
 * Formule d'impact du CDC : 1 kg sauvé = 2 repas = 2,5 kg de CO2 évité. Les coefficients viennent de
 * {@code n3awen.impact.*}. Le calcul se fait sur le total de kilos, jamais don par don, pour ne pas cumuler les arrondis.
 */
@Component
public class ImpactCalculator {

    private final N3awenProperties.Impact coefficients;

    public ImpactCalculator(N3awenProperties properties) {
        this.coefficients = properties.impact();
    }

    /** Repas estimés, arrondis à l'entier le plus proche (0,5 vers le haut). */
    public int meals(BigDecimal kg) {
        return kg.multiply(coefficients.mealsPerKg()).setScale(0, RoundingMode.HALF_UP).intValueExact();
    }

    /** CO2 évité en kg, à une décimale. */
    public BigDecimal co2Kg(BigDecimal kg) {
        return kg.multiply(coefficients.co2PerKg()).setScale(1, RoundingMode.HALF_UP);
    }
}
