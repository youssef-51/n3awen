package ma.n3awen.core.gamification.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.gamification.dto.CollectionPoints;
import ma.n3awen.core.gamification.model.PointReason;
import ma.n3awen.core.gamification.repository.PointsRepository;
import ma.n3awen.core.shared.event.GamificationEvents.BadgeEarned;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-25 (N3W-34) : crédite les points au moment de la collecte, et seulement là.
 * US-26 (N3W-35) : la même transaction attribue les badges dont le seuil de kilos est atteint (100, 500, 1000 kg),
 * et (N3W-67) publie un événement par badge gagné pour prévenir son propriétaire.
 * MANDATORY : l'appel échoue s'il n'y a pas de transaction en cours. Les points doivent être écrits ou annulés
 * avec la collecte, jamais seuls.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PointsService {

    private final PointsRepository repository;
    private final OutboxService outbox;

    /**
     * Le donateur reçoit poids × 10, l'association poids × 5 ; les deux voient leur total de kilos augmenter, et
     * gagnent les badges dont ce total atteint le seuil.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public CollectionPoints creditCollection(UUID donorId, UUID associationId, UUID donationId,
            BigDecimal weightKg, Instant now) {
        var at = now.atOffset(ZoneOffset.UTC);
        int donor = PointsCalculator.donorPoints(weightKg);
        int association = PointsCalculator.associationPoints(weightKg);
        repository.credit(donorId, donor, PointReason.COLLECTED_DONOR, donationId, weightKg, at);
        repository.credit(associationId, association, PointReason.COLLECTED_ASSOCIATION, donationId, weightKg, at);
        award(donorId, at);
        award(associationId, at);
        return new CollectionPoints(donor, association);
    }

    private void award(UUID userId, java.time.OffsetDateTime at) {
        for (var badge : repository.awardBadges(userId, at)) {
            outbox.publish(Topics.BADGE_EARNED, userId,
                    new BadgeEarned(userId, badge.code(), badge.name(), badge.thresholdKg()));
            log.info("Utilisateur {} : badge {} obtenu", userId, badge.code());
        }
    }

    /**
     * Retire {@code points} à l'utilisateur : ligne PENALTY de −points dans l'historique, compteur mis à jour.
     * Même règle que le crédit : dans la transaction de l'appelant, ici celle de la libération (CDC 6.8).
     * Le total peut devenir négatif : l'historique reste la somme exacte de ses lignes.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void penalize(UUID userId, UUID donationId, int points, Instant now) {
        repository.credit(userId, -points, PointReason.PENALTY, donationId, BigDecimal.ZERO,
                now.atOffset(ZoneOffset.UTC));
    }

    /** Résultat d'une annulation de pénalité : points rendus, et si c'était la plus récente (donc celle du blocage en cours). */
    public record PenaltyCancellation(int pointsRestored, boolean wasLatest) {
    }

    /**
     * Annule la pénalité infligée à l'occasion de la non-collecte de ce don (réclamation acceptée, CDC 6.8) :
     * ligne PENALTY_CANCELLED de +20, la ligne d'origine reste. Vide si aucune pénalité n'avait été appliquée,
     * ou si elle était déjà annulée. {@code since} : échéance de la réservation contestée.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<PenaltyCancellation> cancelPenalty(UUID userId, UUID donationId, Instant since, Instant now) {
        return repository.findCancellablePenalty(userId, donationId, since).map(penalty -> {
            repository.cancelPenalty(userId, penalty, donationId, now.atOffset(ZoneOffset.UTC));
            return new PenaltyCancellation(-penalty.points(), penalty.latest());
        });
    }

    /** Date de la dernière pénalité : le compteur de non-collectes repart de zéro à ce moment-là. */
    @Transactional(readOnly = true)
    public Optional<Instant> lastPenaltyAt(UUID userId) {
        return repository.lastPenaltyAt(userId);
    }

    /** Nombre de pénalités (donc de blocages) depuis {@code since}. */
    @Transactional(readOnly = true)
    public int penaltiesSince(UUID userId, Instant since) {
        return repository.countPenaltiesSince(userId, since);
    }
}
