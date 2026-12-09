package ma.n3awen.core.donation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche planifiée d'élargissement du rayon (US-24) : toutes les 60 s, une seule instance à la fois (ShedLock).
 * Réglable avec n3awen.matching.widen-delay ; le délai avant élargissement est n3awen.matching.widen-after.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DonationWideningJob {

    private final DonationWideningService service;

    @Scheduled(fixedDelayString = "${n3awen.matching.widen-delay:PT60S}")
    @SchedulerLock(name = "radiusWidening", lockAtMostFor = "PT55S", lockAtLeastFor = "PT0S")
    public void run() {
        try {
            int widened = service.widenUnreservedDonations();
            if (widened > 0) {
                log.info("{} don(s) élargi(s) à un rayon plus grand", widened);
            }
        } catch (RuntimeException e) {
            // Ne jamais faire tomber le scheduler : le prochain passage réessaie.
            log.warn("Élargissement du rayon impossible, nouvel essai au prochain passage : {}", e.toString());
        }
    }
}
