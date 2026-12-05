package ma.n3awen.core.reservation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche planifiée de libération des réservations expirées (US-17). Une seule instance à la fois (ShedLock).
 * Période par défaut 15 s : le don redevient AVAILABLE en moins de 30 s même en comptant la durée du traitement
 * (réglable avec n3awen.reservations.release-delay).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservationReleaseJob {

    private final ReservationReleaseService service;

    @Scheduled(fixedDelayString = "${n3awen.reservations.release-delay:PT15S}")
    @SchedulerLock(name = "reservationRelease", lockAtMostFor = "PT30S", lockAtLeastFor = "PT0S")
    public void run() {
        try {
            int released = service.releaseExpiredReservations();
            if (released > 0) {
                log.info("{} réservation(s) libérée(s)", released);
            }
        } catch (RuntimeException e) {
            // Ne jamais faire tomber le scheduler : le prochain passage réessaie.
            log.warn("Libération des réservations impossible, nouvel essai au prochain passage : {}", e.toString());
        }
    }
}
