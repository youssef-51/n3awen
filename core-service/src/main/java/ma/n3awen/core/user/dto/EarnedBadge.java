package ma.n3awen.core.user.dto;

import java.time.Instant;

/** Un badge obtenu : son code, son nom, le seuil de kilos qui l'a débloqué et la date d'obtention. */
public record EarnedBadge(String code, String name, int thresholdKg, Instant earnedAt) {
}
