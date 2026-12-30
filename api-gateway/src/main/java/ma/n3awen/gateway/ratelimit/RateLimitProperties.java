package ma.n3awen.gateway.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limites par adresse IP (CDC 6.7 et 14.2), section "n3awen.rate-limit" de application.yml.
 *
 * @param enabled              false : aucune limite
 * @param apiPerMinute         requêtes par minute et par IP sur /api/** (photos exclues)
 * @param loginPerMinute       tentatives de connexion par minute et par IP
 * @param trustForwardedHeader true : l'IP du client est lue dans X-Forwarded-For (dernière valeur, ajoutée par
 *                             Caddy). À n'activer que derrière un proxy qui réécrit cet en-tête.
 */
@ConfigurationProperties(prefix = "n3awen.rate-limit")
public record RateLimitProperties(boolean enabled, int apiPerMinute, int loginPerMinute,
        boolean trustForwardedHeader) {
}
