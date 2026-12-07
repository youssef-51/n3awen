package ma.n3awen.core.reservation.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.AdminEvents.AdminAlert;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserBlockService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Non-collectes d'une association et pénalité (CDC 6.8, diagramme 05).
 * Une non-collecte est une réservation RELEASED (jamais CANCELLED ni COLLECTED). Le compteur n'est pas stocké :
 * il se calcule sur les réservations, depuis 30 jours ou depuis la dernière pénalité si elle est plus récente.
 */
@Service
@RequiredArgsConstructor
public class NoShowService {

    /** Type de l'alerte envoyée à l'admin quand le blocage automatique n'est plus appliqué. */
    public static final String REPEATED_BLOCKS = "REPEATED_BLOCKS";

    private final ReservationReleaseRepository repository;
    private final PointsService points;
    private final UserBlockService userBlocks;
    private final OutboxService outbox;
    private final N3awenProperties properties;

    /** Non-collectes comptées à l'instant {@code now} : fenêtre glissante de 30 jours, remise à zéro par une pénalité. */
    @Transactional(readOnly = true)
    public int currentCount(UUID associationId, Instant now) {
        Instant since = now.minus(properties.penalty().window());
        Instant lastPenalty = points.lastPenaltyAt(associationId).orElse(null);
        if (lastPenalty != null && lastPenalty.isAfter(since)) {
            since = lastPenalty;
        }
        return repository.countNoShows(associationId, since);
    }

    /**
     * Applique la pénalité si {@code count} atteint le seuil : −20 points, puis blocage de 24 h, ou alerte admin à
     * la place du blocage quand c'est le 3e blocage en 90 jours. Tout s'écrit dans la transaction de la libération.
     *
     * @return true si une pénalité a été appliquée
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean penalizeIfThresholdReached(UUID associationId, UUID donationId, int count, Instant now) {
        var penalty = properties.penalty();
        if (count < penalty.noShowThreshold()) {
            return false;
        }
        points.penalize(associationId, donationId, penalty.points(), now);

        // La pénalité qu'on vient d'écrire compte déjà dans ce total
        int blocks = points.penaltiesSince(associationId, now.minus(penalty.repeatWindow()));
        if (blocks >= penalty.repeatBlockCount()) {
            outbox.publish(Topics.ADMIN_ALERT, associationId, new AdminAlert(REPEATED_BLOCKS, associationId,
                    userBlocks.nameOf(associationId), blocks, (int) penalty.repeatWindow().toDays(),
                    userBlocks.activeAdminIds()));
        } else {
            Instant until = now.plus(penalty.blockDuration());
            userBlocks.block(associationId, until, now);
            outbox.publish(Topics.ASSOCIATION_BLOCKED, associationId,
                    new AssociationBlocked(associationId, until, penalty.points()));
        }
        return true;
    }
}
