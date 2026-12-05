package ma.n3awen.core.matching.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Remet l'index Redis Geo d'accord avec PostgreSQL : au démarrage, puis toutes les 5 minutes
 * (n3awen.matching.reindex-delay). Utile si Redis a redémarré sans données, ou si une mise à jour de l'index
 * a échoué. L'opération est idempotente et légère (une ligne par association ACTIVE) : pas de verrou ShedLock,
 * deux instances qui la lancent en même temps obtiennent le même résultat.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AssociationIndexJob {

    private final MatchingService matching;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    @Scheduled(initialDelayString = "${n3awen.matching.reindex-delay:PT5M}",
            fixedDelayString = "${n3awen.matching.reindex-delay:PT5M}")
    public void run() {
        try {
            int indexed = matching.reindexAll();
            log.info("Index Redis Geo des associations reconstruit : {} association(s) ACTIVE", indexed);
        } catch (RuntimeException e) {
            // Ne jamais faire tomber le démarrage ni le scheduler : le prochain passage réessaie.
            log.warn("Reconstruction de l'index Redis Geo impossible, nouvel essai au prochain passage : {}", e.toString());
        }
    }
}
