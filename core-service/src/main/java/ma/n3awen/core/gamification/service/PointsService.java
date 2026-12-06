package ma.n3awen.core.gamification.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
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
}
