package ma.n3awen.core.user.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.shared.storage.PhotoStorage;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AccountDeletionRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-06 (N3W-16) : l'utilisateur supprime son compte (loi 09-08). Données personnelles anonymisées, historique des
 * dons conservé sans nom, statut DELETED (diagramme 08), sessions coupées, dons et réservations en cours annulés.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountDeletionService {

    private final UserRepository users;
    private final AccountDeletionRepository deletion;
    private final AccountActivityReleaser activity;
    private final MatchingService matching;
    private final PhotoStorage photos;
    private final DocumentStorage documents;
    private final Clock clock;

    @Transactional
    public void delete(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.getType() == UserType.ADMIN) {
            // Pas d'auto-suppression : l'application ne doit jamais se retrouver sans administrateur.
            throw new BusinessException(ErrorCode.FORBIDDEN, "Un compte administrateur ne peut pas être supprimé ici");
        }
        if (!user.getStatus().canLogin()) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }

        var now = clock.instant();
        activity.release(user, now);
        var files = deletion.anonymize(userId, now).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.getType() == UserType.ASSOCIATION) {
            matching.refreshAssociation(userId); // DELETED : retirée de l'index des associations à prévenir
        }
        afterCommit(() -> deleteFiles(userId, files));
        log.info("Compte {} ({}) supprimé et anonymisé à la demande de l'utilisateur", userId, user.getType());
    }

    /** Les fichiers ne sont effacés qu'une fois la transaction validée ; un échec n'annule pas la suppression. */
    private void deleteFiles(UUID userId, AccountDeletionRepository.Files files) {
        try {
            if (files.photoKey() != null) {
                photos.delete(files.photoKey());
            }
            if (files.documentKey() != null) {
                documents.delete(files.documentKey());
            }
        } catch (RuntimeException e) {
            log.warn("Fichiers du compte {} non supprimés du stockage, à purger à la main : {}", userId, e.toString());
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
