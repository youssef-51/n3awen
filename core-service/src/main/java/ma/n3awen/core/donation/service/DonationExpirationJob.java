package ma.n3awen.core.donation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche planifiée d'expiration des dons (US-13). Une seule instance à la fois (ShedLock).
 * Période par défaut 30 s : un don expiré passe EXPIRED en moins de 60 s même en comptant la durée du traitement
 * (réglable avec n3awen.donations.expiration-delay).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DonationExpirationJob {

    private final DonationExpirationService service;

    @Scheduled(fixedDelayString = "${n3awen.donations.expiration-delay:PT30S}")
    @SchedulerLock(name = "donationExpiration", lockAtMostFor = "PT50S", lockAtLeastFor = "PT0S")
    public void run() {
        try {
            int expired = service.expireOverdueDonations();
            if (expired > 0) {
                log.info("{} don(s) expiré(s)", expired);
            }
        } catch (RuntimeException e) {
            // Ne jamais faire tomber le scheduler : le prochain passage réessaie.
            log.warn("Expiration des dons impossible, nouvel essai au prochain passage : {}", e.toString());
        }
    }
}
