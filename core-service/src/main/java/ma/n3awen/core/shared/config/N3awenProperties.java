package ma.n3awen.core.shared.config;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Paramètres métier, lus depuis la section "n3awen" de application.yml.
 * Exemple d'injection : public ReservationService(N3awenProperties props) { ... props.reservation().ttl() ... }
 */
@ConfigurationProperties(prefix = "n3awen")
public record N3awenProperties(
        String publicBaseUrl,
        Jwt jwt,
        Reservation reservation,
        Matching matching,
        Impact impact,
        Points points,
        Penalty penalty) {

    public record Jwt(Duration accessTokenTtl, Duration refreshTokenTtl) {
    }

    public record Reservation(Duration ttl, int maxActivePerAssociation) {
    }

    public record Matching(int defaultRadiusKm, int widenedRadiusKm, Duration widenAfter) {
    }

    public record Impact(BigDecimal mealsPerKg, BigDecimal co2PerKg) {
    }

    public record Points(int donorPerKg, int associationPerKg) {
    }

    /**
     * Pénalité de non-collecte (CDC 6.8). {@code repeatBlockCount} blocages sur {@code repeatWindow} :
     * plus de blocage automatique, une alerte à l'administrateur à la place.
     */
    public record Penalty(int noShowThreshold, Duration window, int points, Duration blockDuration,
            int repeatBlockCount, Duration repeatWindow) {
    }
}
