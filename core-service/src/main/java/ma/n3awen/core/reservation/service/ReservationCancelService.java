package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationCancelRepository;
import ma.n3awen.core.reservation.repository.ReservationCancelRepository.Target;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-20 (N3W-23) : l'association ou le donateur concerné annule une réservation (diagramme 08).
 * Réservation CANCELLED, don AVAILABLE et événement donation.cancelled (outbox) dans une seule transaction.
 *
 * <p>Une annulation volontaire n'est jamais une non-collecte (règle 6.8) : le statut CANCELLED n'entre pas dans le
 * compteur, qui ne lit que RELEASED. Pour que cela ne serve pas à échapper à la pénalité, une réservation dont le
 * délai est écoulé ne peut plus être annulée : le job de libération la traite alors comme une non-collecte.
 */
@Service
@RequiredArgsConstructor
public class ReservationCancelService {

    private final ReservationCancelRepository repository;
    private final DonationStateService donationState;
    private final OutboxService outbox;
    private final Clock clock;

    @Transactional
    public void cancel(UUID userId, UUID reservationId) {
        Instant now = clock.instant();

        // Ni l'association ni le donateur de ce don : introuvable, on ne révèle pas son existence.
        Target reservation = repository.findForCancel(reservationId)
                .filter(r -> r.associationId().equals(userId) || r.donorId().equals(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));

        if (reservation.status() != ReservationStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.RESERVATION_NOT_ACTIVE, "Cette réservation n'est plus active");
        }
        if (!reservation.expiresAt().isAfter(now)) {
            throw new BusinessException(ErrorCode.RESERVATION_EXPIRED,
                    "Le délai de réservation est écoulé : elle sera libérée automatiquement");
        }
        // La ligne est verrouillée et son état vient d'être vérifié : la mise à jour ne peut pas échouer.
        if (!repository.markCancelled(reservation.id())) {
            throw new IllegalStateException("Réservation " + reservation.id() + " modifiée pendant l'annulation");
        }

        // Don annulé ou masqué entre-temps : la réservation est annulée mais le don ne revient pas, pas d'événement.
        if (donationState.release(reservation.donationId(), now).isPresent()) {
            String cancelledBy = reservation.associationId().equals(userId) ? "ASSOCIATION" : "DONOR";
            outbox.publish(Topics.DONATION_CANCELLED, reservation.donationId(),
                    new DonationCancelled(reservation.donationId(), reservation.donorId(),
                            reservation.associationId(), cancelledBy, reservation.id()));
        }
    }
}
