package ma.n3awen.core.matching.service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.matching.dto.Recipient;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands.DistanceUnit;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoSearchCommandArgs;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Component;

/**
 * Index Redis Geo des associations ACTIVE (ADR-007) : GEOADD / ZREM pour le tenir à jour, GEOSEARCH pour
 * trouver les destinataires d'un don en quelques millisecondes. Les membres sont les identifiants d'association.
 * Redis n'est jamais la source de vérité : MatchingService reconstruit l'index depuis PostgreSQL.
 */
@Component
@RequiredArgsConstructor
class AssociationGeoIndex {

    static final String KEY = "geo:associations";

    private final StringRedisTemplate redis;

    void add(UUID associationId, double lat, double lng) {
        redis.opsForGeo().add(KEY, new Point(lng, lat), associationId.toString()); // Point(x = longitude, y = latitude)
    }

    void remove(Collection<String> members) {
        if (!members.isEmpty()) {
            redis.opsForGeo().remove(KEY, members.toArray(String[]::new));
        }
    }

    /**
     * Associations à moins de radiusKm avec leur distance en mètres, de la plus proche à la plus éloignée
     * (GEOSEARCH ... ASC WITHDIST). Rayon et distances sont en mètres pour éviter toute conversion.
     */
    List<Recipient> search(double lat, double lng, int radiusKm) {
        var results = redis.opsForGeo().search(KEY,
                GeoReference.<String>fromCoordinate(lng, lat),
                new Distance(radiusKm * 1000.0, DistanceUnit.METERS),
                GeoSearchCommandArgs.newGeoSearchArgs().includeDistance().sortAscending());
        if (results == null) {
            return List.of();
        }
        return results.getContent().stream()
                .map(result -> new Recipient(UUID.fromString(result.getContent().getName()),
                        (int) Math.round(result.getDistance().getValue())))
                .toList();
    }

    /** Tous les membres de l'index (un ensemble géographique Redis est un ensemble trié). */
    Set<String> members() {
        Set<String> members = redis.opsForZSet().range(KEY, 0, -1);
        return members == null ? Set.of() : members;
    }
}
