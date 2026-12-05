package ma.n3awen.core.donation.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
}
