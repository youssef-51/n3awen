package ma.n3awen.core.user.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.GeoPoint;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Façade du module user pour les autres modules (ils ne touchent jamais à UserRepository). */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository users;

    /**
     * Vérifie en base (pas seulement dans le JWT) que le compte est un donateur actif,
     * puis renvoie sa position, reprise comme position du don.
     */
    @Transactional(readOnly = true)
    public GeoPoint requireActiveDonorLocation(UUID userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));
        if (user.getType() != UserType.DONOR || user.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        var loc = users.findLocation(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));
        return new GeoPoint(loc.getLat(), loc.getLng());
    }

    /**
     * Garde d'accès (US-03) : une association non ACTIVE (dossier en attente, refusé, suspendue...) n'a accès
     * ni à la recherche de dons, ni au détail, ni à la réservation. À appeler au début de chacun de ces services.
     */
    @Transactional(readOnly = true)
    public void requireActiveAssociation(UUID userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));
        if (user.getType() != UserType.ASSOCIATION || user.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE,
                    "Votre association doit être vérifiée pour accéder à cette fonctionnalité");
        }
    }

    /**
     * Garde de réservation (US-15) : association ACTIVE (sinon 403 ACCOUNT_NOT_ACTIVE) et non bloquée
     * (blocked_until dans le futur : 403 ASSOCIATION_BLOCKED avec la date de fin dans les détails).
     */
    @Transactional(readOnly = true)
    public void requireCanReserve(UUID userId, Instant now) {
        requireActiveAssociation(userId);
        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));
        Instant blockedUntil = user.getBlockedUntil();
        if (blockedUntil != null && blockedUntil.isAfter(now)) {
            throw new BusinessException(ErrorCode.ASSOCIATION_BLOCKED,
                    "Réservations bloquées jusqu'au " + blockedUntil,
                    Map.of("blockedUntil", blockedUntil.toString()));
        }
    }
}
