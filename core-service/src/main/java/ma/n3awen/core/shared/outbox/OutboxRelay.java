package ma.n3awen.core.shared.outbox;

import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Relais outbox → Kafka (N3W-52). Toutes les 500 ms :
 * lit les événements non publiés, les envoie sur Kafka (clé = id du don ou de l'association),
 * puis renseigne published_at.
 *
 * Garanties :
 * - livraison "au moins une fois" : si l'application plante entre l'envoi et le marquage, l'événement est
 *   renvoyé ; le consommateur ignore les eventId déjà traités ;
 * - ordre conservé : au premier échec d'envoi, on s'arrête et on réessaie au prochain tour ;
 * - Kafka indisponible : rien n'est perdu, les événements restent dans la table ;
 * - une seule instance à la fois (ShedLock).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxRelay {

    static final int BATCH_SIZE = 100;
    static final long SEND_TIMEOUT_SECONDS = 5;

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;

    @Scheduled(fixedDelayString = "${n3awen.outbox.relay-delay:PT0.5S}")
    @SchedulerLock(name = "outboxRelay", lockAtMostFor = "PT30S", lockAtLeastFor = "PT0S")
    public void relay() {
        List<OutboxMessage> pending = outbox.findUnpublished(BATCH_SIZE);
        for (OutboxMessage message : pending) {
            try {
                kafka.send(message.topic(), message.aggregateId().toString(), message.payload())
                        .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("Kafka indisponible, {} événement(s) en attente (réessai au prochain tour) : {}",
                        pending.size(), e.toString());
                return;
            }
            outbox.markPublished(message.id());
        }
    }
}
