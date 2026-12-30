package ma.n3awen.core.shared.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limites anti-abus par adresse IP (N3W-54, CDC 6.7 et 14.2), section "n3awen.rate-limit" de application.yml.
 *
 * @param enabled               false : aucune limite (tests ou machine de développement)
 * @param apiPerMinute          requêtes par minute et par IP sur /api/** (photos exclues)
 * @param loginPerMinute        tentatives de connexion par minute et par IP
 * @param trustForwardedHeader  true : l'IP du client est lue dans X-Forwarded-For. À n'activer que derrière un proxy
 *                              (Caddy) qui réécrit cet en-tête ; sinon n'importe quel client pourrait le falsifier.
 */
@ConfigurationProperties(prefix = "n3awen.rate-limit")
public record RateLimitProperties(boolean enabled, int apiPerMinute, int loginPerMinute,
        boolean trustForwardedHeader) {
}
