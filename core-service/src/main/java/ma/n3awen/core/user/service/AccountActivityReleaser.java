package ma.n3awen.core.user.service;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AccountCleanupRepository;
import org.springframework.stereotype.Component;

/**
 * Traite les dons et réservations en cours d'un compte qui cesse d'être actif (suspension, bannissement : US-05 ;
 * suppression : US-06). À appeler dans la transaction qui change le statut.
 *
 * <p>Donateur : ses dons en ligne sont annulés (et la réservation en cours avec). Association : ses réservations
 * en cours sont annulées et les dons reviennent sur la carte, sans pénalité de non-collecte. Les événements
 * reprennent ceux de l'annulation volontaire, que notification-service sait déjà traiter.
 */
@Component
@RequiredArgsConstructor
public class AccountActivityReleaser {

    private final AccountCleanupRepository cleanup;
    private final OutboxService outbox;

    public void release(User user, Instant now) {
        if (user.getType() == UserType.DONOR) {
            for (var d : cleanup.cancelDonorDonations(user.getId(), now)) {
                outbox.publish(Topics.DONATION_CANCELLED, d.donationId(),
                        new DonationCancelled(d.donationId(), d.donorId(), d.associationId(), "DONOR", null));
            }
        } else if (user.getType() == UserType.ASSOCIATION) {
            for (var r : cleanup.cancelAssociationReservations(user.getId(), now)) {
                outbox.publish(Topics.DONATION_CANCELLED, r.donationId(),
                        new DonationCancelled(r.donationId(), r.donorId(), user.getId(), "ASSOCIATION",
                                r.reservationId()));
            }
        }
    }
}
