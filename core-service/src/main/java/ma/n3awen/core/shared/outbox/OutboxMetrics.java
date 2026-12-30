package ma.n3awen.core.shared.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Métrique n3awen.outbox.pending : nombre d'événements en attente de publication sur Kafka (N3W-46).
 * Proche de 0 en fonctionnement normal (le relais publie toutes les 0,5 s) ; elle grimpe quand Kafka est
 * indisponible. Affichée dans le tableau de bord Grafana.
 */
@Component
@Slf4j
public class OutboxMetrics {

    public OutboxMetrics(OutboxRepository outbox, MeterRegistry meters) {
        Gauge.builder("n3awen.outbox.pending", outbox, OutboxMetrics::pending)
                .description("Événements de l'outbox pas encore publiés sur Kafka")
                .register(meters);
    }

    static double pending(OutboxRepository outbox) {
        try {
            return outbox.countUnpublished();
        } catch (RuntimeException e) {
            log.warn("Mesure de l'outbox impossible : {}", e.toString());
            return Double.NaN;
        }
    }
}
