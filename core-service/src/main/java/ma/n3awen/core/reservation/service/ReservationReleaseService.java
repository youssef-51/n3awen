package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository.Released;
import ma.n3awen.core.shared.event.DonationEvents.DonationReleased;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-17 (N3W-24) : libération automatique des réservations non collectées (diagramme 05, scénario 5).
 * Réservation RELEASED, don AVAILABLE, événement donation.released (outbox) et, au seuil, pénalité et blocage
 * (N3W-28) sont écrits dans une seule transaction.
 */
@Service
@RequiredArgsConstructor
public class ReservationReleaseService {

    /** Taille maximale d'un lot par passage ; s'il en reste, le passage suivant les prend. */
    static final int BATCH_SIZE = 200;

    private final ReservationReleaseRepository repository;
    private final DonationStateService donationState;
    private final OutboxService outbox;
    private final NoShowService noShowService;
    private final Clock clock;

    /** @return le nombre de réservations libérées */
    @Transactional
    public int releaseExpiredReservations() {
        Instant now = clock.instant();
        List<Released> released = repository.releaseExpired(now, BATCH_SIZE);

        for (Released reservation : released) {
            Optional<UUID> donorId = donationState.release(reservation.donationId(), now);
            // Compteur après cette libération, avant une éventuelle remise à zéro : « 3/3 » reste visible dans l'événement
            int noShows = noShowService.currentCount(reservation.associationId(), now);
            // Don annulé ou masqué entre-temps : la réservation est libérée mais le don ne revient pas, pas d'événement.
            donorId.ifPresent(donor -> outbox.publish(Topics.DONATION_RELEASED, reservation.donationId(),
                    new DonationReleased(reservation.donationId(), reservation.reservationId(), donor,
                            reservation.associationId(), noShows)));
            noShowService.penalizeIfThresholdReached(reservation.associationId(), reservation.donationId(), noShows,
                    now);
        }
        return released.size();
    }
}
