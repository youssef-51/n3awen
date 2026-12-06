package ma.n3awen.core.gamification.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Règle des points du CDC (section 6.6) : donateur = poids × 10, association = poids × 5, arrondi à l'entier.
 * Le demi-point est arrondi vers le haut : 12,5 kg donnent 62,5 donc 63 points à l'association.
 */
public final class PointsCalculator {

    static final BigDecimal DONOR_POINTS_PER_KG = BigDecimal.TEN;
    static final BigDecimal ASSOCIATION_POINTS_PER_KG = BigDecimal.valueOf(5);

    private PointsCalculator() {
    }

    public static int donorPoints(BigDecimal weightKg) {
        return round(weightKg.multiply(DONOR_POINTS_PER_KG));
    }

    public static int associationPoints(BigDecimal weightKg) {
        return round(weightKg.multiply(ASSOCIATION_POINTS_PER_KG));
    }

    private static int round(BigDecimal points) {
        return points.setScale(0, RoundingMode.HALF_UP).intValueExact();
    }
}
