package ma.n3awen.core.matching.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.matching.dto.Recipient;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Associations autour d'une position (PostGIS). Lecture seule : la base est la source de vérité,
 * l'index Redis Geo n'en est qu'une copie rapide pour la notification instantanée.
 * ST_DWithin utilise l'index GIST idx_users_location ; la distance est en mètres (geography).
 */
@Repository
@RequiredArgsConstructor
public class MatchingRepository {

    /** Association ACTIVE avec sa position. */
    public record LocatedAssociation(UUID id, double lat, double lng) {
    }

    private final JdbcClient jdbc;

    /** Position de l'association si son compte est ACTIVE, sinon vide (en attente, rejeté, suspendu, banni...). */
    public Optional<LocatedAssociation> findActiveAssociation(UUID id) {
        return jdbc.sql("""
                SELECT id,
                       public.ST_Y(CAST(location AS public.geometry)) AS lat,
                       public.ST_X(CAST(location AS public.geometry)) AS lng
                FROM users
                WHERE id = :id AND type = 'ASSOCIATION' AND status = 'ACTIVE'
                """)
                .param("id", id)
                .query((rs, rowNum) -> new LocatedAssociation(
                        rs.getObject("id", UUID.class), rs.getDouble("lat"), rs.getDouble("lng")))
                .optional();
    }

    /** Toutes les associations ACTIVE : sert à reconstruire l'index Redis. */
    public List<LocatedAssociation> findAllActiveAssociations() {
        return jdbc.sql("""
                SELECT id,
                       public.ST_Y(CAST(location AS public.geometry)) AS lat,
                       public.ST_X(CAST(location AS public.geometry)) AS lng
                FROM users
                WHERE type = 'ASSOCIATION' AND status = 'ACTIVE'
                """)
                .query((rs, rowNum) -> new LocatedAssociation(
                        rs.getObject("id", UUID.class), rs.getDouble("lat"), rs.getDouble("lng")))
                .list();
    }

    /**
     * Associations ACTIVE à moins de radiusMeters de la position, avec leur distance en mètres,
     * de la plus proche à la plus éloignée.
     */
    public List<Recipient> findActiveAssociationsWithin(double lat, double lng, double radiusMeters) {
        return jdbc.sql("""
                SELECT id,
                       public.ST_Distance(location,
                           CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography)) AS distance_m
                FROM users
                WHERE type = 'ASSOCIATION' AND status = 'ACTIVE'
                  AND public.ST_DWithin(location,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(:lng, :lat), 4326) AS public.geography),
                        :radiusMeters)
                ORDER BY distance_m, id
                """)
                .param("lat", lat)
                .param("lng", lng)
                .param("radiusMeters", radiusMeters)
                .query((rs, rowNum) -> new Recipient(
                        rs.getObject("id", UUID.class), (int) Math.round(rs.getDouble("distance_m"))))
                .list();
    }
}
