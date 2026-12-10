package ma.n3awen.core.gamification.dto;

/** Un badge qui vient d'être attribué : son code, son nom et le seuil de kilos qui l'a débloqué. */
public record BadgeAward(String code, String name, int thresholdKg) {
}
