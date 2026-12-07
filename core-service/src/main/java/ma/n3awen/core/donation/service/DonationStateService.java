package ma.n3awen.core.donation.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationCollection;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Façade du module donation pour les changements de statut demandés par les autres modules. */
@Service
@RequiredArgsConstructor
public class DonationStateService {

    private final DonationStateRepository repository;

    /**
     * Réserve le don : AVAILABLE -> RESERVED, atomiquement.
     *
     * @return l'identifiant du donateur (pour l'événement donation.reserved)
     * @throws BusinessException DONATION_NOT_FOUND (404) si le don n'existe pas,
     *                           DONATION_NOT_AVAILABLE (409) s'il est déjà réservé, expiré, annulé...
     */
    @Transactional
    public UUID reserve(UUID donationId, Instant now) {
        return repository.markReserved(donationId, now).orElseThrow(() ->
                repository.exists(donationId)
                        ? new BusinessException(ErrorCode.DONATION_NOT_AVAILABLE, "Ce don n'est plus disponible")
                        : new BusinessException(ErrorCode.DONATION_NOT_FOUND));
    }

    /**
     * Libère le don quand sa réservation expire : RESERVED -> AVAILABLE. Si l'heure limite du don est aussi passée,
     * DonationExpirationJob le fera expirer au passage suivant.
     *
     * @return l'identifiant du donateur si le don est redevenu disponible, vide si son statut avait déjà changé
     */
    @Transactional
    public Optional<UUID> release(UUID donationId, Instant now) {
        return repository.markAvailable(donationId, now);
    }

    /** Réclamation acceptée : AVAILABLE ou EXPIRED -> COLLECTED. @return false si le don est dans un autre statut. */
    @Transactional
    public boolean collectAfterDispute(UUID donationId, Instant now) {
        return repository.markCollectedAfterDispute(donationId, now);
    }

    /**
     * Collecte confirmée : RESERVED -> COLLECTED.
     *
     * @return le donateur et le poids, vide si le don n'est plus RESERVED (annulé ou masqué entre-temps)
     */
    @Transactional
    public Optional<DonationCollection> collect(UUID donationId, Instant now) {
        return repository.markCollected(donationId, now);
    }
}
