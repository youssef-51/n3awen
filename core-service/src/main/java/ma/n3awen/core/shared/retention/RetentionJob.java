package ma.n3awen.core.shared.retention;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.shared.storage.DocumentStorage;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Rétention des données (N3W-45, loi 09-08), une fois par nuit et sur une seule instance (ShedLock) :
 * <ul>
 *   <li>événements outbox déjà publiés : 7 jours (n3awen.retention.outbox) ; ceux qui ne sont pas partis restent ;</li>
 *   <li>justificatif d'une association refusée : supprimé 30 jours après le refus (n3awen.retention.rejected-document).</li>
 * </ul>
 * Les notifications (90 jours) et processed_events relèvent de notification-service.
 */
@Component
@Slf4j
public class RetentionJob {

    static final int DOCUMENTS_PER_RUN = 200;

    private final RetentionRepository repository;
    private final DocumentStorage documents;
    private final Clock clock;
    private final Duration outboxRetention;
    private final Duration rejectedDocumentRetention;

    public RetentionJob(RetentionRepository repository, DocumentStorage documents, Clock clock,
                        @Value("${n3awen.retention.outbox:7d}") Duration outboxRetention,
                        @Value("${n3awen.retention.rejected-document:30d}") Duration rejectedDocumentRetention) {
        this.repository = repository;
        this.documents = documents;
        this.clock = clock;
        this.outboxRetention = outboxRetention;
        this.rejectedDocumentRetention = rejectedDocumentRetention;
    }

    @Scheduled(cron = "${n3awen.retention.cron:0 15 3 * * *}")
    @SchedulerLock(name = "dataRetention", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void run() {
        Instant now = clock.instant();
        try {
            purgeOutbox(now);
        } catch (RuntimeException e) {
            log.warn("Purge de l'outbox impossible, nouvel essai demain : {}", e.toString());
        }
        try {
            purgeRejectedDocuments(now);
        } catch (RuntimeException e) {
            log.warn("Purge des justificatifs refusés impossible, nouvel essai demain : {}", e.toString());
        }
    }

    int purgeOutbox(Instant now) {
        int deleted = repository.deletePublishedOutboxBefore(now.minus(outboxRetention));
        if (deleted > 0) {
            log.info("{} événements outbox publiés depuis plus de {} supprimés", deleted, outboxRetention);
        }
        return deleted;
    }

    /**
     * Le fichier est supprimé AVANT d'oublier sa clé : si le stockage est indisponible, la clé reste et la nuit
     * suivante réessaie (la suppression d'un fichier absent est sans effet).
     */
    int purgeRejectedDocuments(Instant now) {
        int purged = 0;
        for (var document : repository.findRejectedDocumentsBefore(now.minus(rejectedDocumentRetention),
                DOCUMENTS_PER_RUN)) {
            try {
                documents.delete(document.documentKey());
                if (repository.clearDocumentKey(document.associationId(), document.documentKey())) {
                    purged++;
                }
            } catch (RuntimeException e) {
                log.warn("Justificatif de l'association {} non supprimé, nouvel essai demain : {}",
                        document.associationId(), e.toString());
            }
        }
        if (purged > 0) {
            log.info("{} justificatifs d'associations refusées depuis plus de {} supprimés", purged,
                    rejectedDocumentRetention);
        }
        return purged;
    }
}
