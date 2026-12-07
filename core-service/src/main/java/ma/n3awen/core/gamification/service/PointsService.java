package ma.n3awen.core.gamification.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.dto.CollectionPoints;
import ma.n3awen.core.gamification.model.PointReason;
import ma.n3awen.core.gamification.repository.PointsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-25 (N3W-34) : crédite les points au moment de la collecte, et seulement là.
 * MANDATORY : l'appel échoue s'il n'y a pas de transaction en cours. Les points doivent être écrits ou annulés
 * avec la collecte, jamais seuls.
 */
@Service
@RequiredArgsConstructor
public class PointsService {

    private final PointsRepository repository;

    /** Le donateur reçoit poids × 10, l'association poids × 5 ; les deux voient leur total de kilos augmenter. */
    @Transactional(propagation = Propagation.MANDATORY)
    public CollectionPoints creditCollection(UUID donorId, UUID associationId, UUID donationId,
            BigDecimal weightKg, Instant now) {
        var at = now.atOffset(ZoneOffset.UTC);
        int donor = PointsCalculator.donorPoints(weightKg);
        int association = PointsCalculator.associationPoints(weightKg);
        repository.credit(donorId, donor, PointReason.COLLECTED_DONOR, donationId, weightKg, at);
        repository.credit(associationId, association, PointReason.COLLECTED_ASSOCIATION, donationId, weightKg, at);
        return new CollectionPoints(donor, association);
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
