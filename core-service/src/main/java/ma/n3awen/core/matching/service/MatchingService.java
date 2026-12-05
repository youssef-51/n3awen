package ma.n3awen.core.matching.service;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.repository.MatchingRepository;
import ma.n3awen.core.user.model.GeoPoint;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Module matching (N3W-29, ADR-007) : quelles associations sont proches d'un don ?
 *
 * <ul>
 *   <li>{@link #findRecipients} : GEOSEARCH sur l'index Redis Geo (notification instantanée). Si Redis est
 *       indisponible, la même recherche est faite dans PostgreSQL avec ST_DWithin : le don est publié et les
 *       associations prévenues quand même.</li>
 *   <li>{@link #refreshAssociation} : à appeler quand le statut d'une association change (approbation du dossier,
 *       suspension, bannissement...). Seules les associations ACTIVE sont dans l'index.</li>
 *   <li>{@link #reindexAll} : reconstruit l'index depuis PostgreSQL (démarrage, Redis vidé ou redémarré).</li>
 * </ul>
 * La recherche des dons autour d'une position (PostGIS) est dans DonationSearchRepository.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MatchingService {

    private final AssociationGeoIndex index;
    private final MatchingRepository repository;

    /**
     * Associations ACTIVE à moins de radiusKm de la position avec leur distance en mètres,
     * de la plus proche à la plus éloignée.
     */
    public List<Recipient> findRecipients(GeoPoint location, int radiusKm) {
        try {
            return index.search(location.lat(), location.lng(), radiusKm);
        } catch (RuntimeException e) {
            log.warn("Redis Geo indisponible, recherche des associations dans PostgreSQL : {}", e.toString());
            return repository.findActiveAssociationsWithin(location.lat(), location.lng(), radiusKm * 1000.0);
        }
    }

    /**
     * Aligne l'index sur l'état de l'association en base : ACTIVE -> présente, tout autre statut -> retirée.
     * Appelé dans la transaction qui change le statut ; l'index n'est touché qu'après le commit, pour qu'une
     * transaction annulée ne laisse pas une association indexée à tort. Un échec Redis ne fait pas échouer
     * l'opération (le passage suivant de reindexAll rattrape).
     */
    public void refreshAssociation(UUID associationId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    syncAssociation(associationId);
                }
            });
        } else {
            syncAssociation(associationId);
        }
    }

    private void syncAssociation(UUID associationId) {
        try {
            repository.findActiveAssociation(associationId).ifPresentOrElse(
                    a -> index.add(a.id(), a.lat(), a.lng()),
                    () -> index.remove(List.of(associationId.toString())));
        } catch (RuntimeException e) {
            log.warn("Index Redis Geo non mis à jour pour l'association {} : {}", associationId, e.toString());
        }
    }

    /** Reconstruit l'index depuis la base : ajoute les ACTIVE manquantes, retire celles qui ne le sont plus. */
    public int reindexAll() {
        var active = repository.findAllActiveAssociations();
        var activeIds = new HashSet<String>();
        for (var association : active) {
            index.add(association.id(), association.lat(), association.lng());
            activeIds.add(association.id().toString());
        }
        var stale = new HashSet<>(index.members());
        stale.removeAll(activeIds);
        index.remove(stale);
        return active.size();
    }
}
