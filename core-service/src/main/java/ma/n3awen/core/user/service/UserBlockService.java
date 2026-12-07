package ma.n3awen.core.user.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.repository.UserBlockRepository;
import ma.n3awen.core.user.repository.UserBlockRepository.Blocked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Façade du module user pour le blocage des réservations (CDC 6.8). Le blocage se lève seul : la garde de
 * réservation compare blocked_until à l'heure courante (UserService.requireCanReserve), aucune tâche n'est planifiée.
 */
@Service
@RequiredArgsConstructor
public class UserBlockService {

    private final UserBlockRepository repository;

    /** Bloque les réservations jusqu'à {@code until}, dans la transaction de l'appelant (celle de la libération). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void block(UUID associationId, Instant until, Instant now) {
        if (!repository.block(associationId, until, now)) {
            throw new IllegalStateException("Association " + associationId + " introuvable : blocage impossible");
        }
    }

    /**
     * Remet blocked_until à vide si un blocage est en cours (pénalité annulée, N3W-51). Sans effet sinon.
     * Dans la transaction de l'appelant : le blocage et la pénalité tombent ensemble.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void liftBlockIfAny(UUID associationId, Instant now) {
        repository.unblock(associationId, now);
    }

    /**
     * Lève le blocage avant terme (admin).
     *
     * @throws BusinessException ASSOCIATION_NOT_FOUND (404) si ce n'est pas une association,
     *                           ASSOCIATION_NOT_BLOCKED (409) si elle n'est pas bloquée en ce moment
     */
    @Transactional
    public void unblock(UUID associationId, Instant now) {
        if (!repository.isAssociation(associationId)) {
            throw new BusinessException(ErrorCode.ASSOCIATION_NOT_FOUND);
        }
        if (!repository.unblock(associationId, now)) {
            throw new BusinessException(ErrorCode.ASSOCIATION_NOT_BLOCKED, "Cette association n'est pas bloquée");
        }
    }

    @Transactional(readOnly = true)
    public List<Blocked> listBlocked(Instant now) {
        return repository.listBlocked(now);
    }

    @Transactional(readOnly = true)
    public String nameOf(UUID userId) {
        return repository.nameOf(userId).orElse("");
    }

    @Transactional(readOnly = true)
    public List<UUID> activeAdminIds() {
        return repository.activeAdminIds();
    }
}
