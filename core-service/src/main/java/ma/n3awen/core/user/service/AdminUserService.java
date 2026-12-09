package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.dto.AdminUserResponse;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AccountCleanupRepository;
import ma.n3awen.core.user.repository.AdminUserRepository;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-05 (N3W-39) : l'admin liste les comptes puis les suspend, les bannit ou les réactive (diagramme 08).
 *
 * <p>Transitions permises : ACTIVE vers SUSPENDED ou BANNED, SUSPENDED vers ACTIVE (réversible) ou BANNED.
 * BANNED est définitif. Le compte d'un administrateur n'est jamais modifiable (donc pas le sien non plus).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminUserService {

    static final int MAX_PAGE_SIZE = 50;

    private final AdminUserRepository adminUsers;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final AccountCleanupRepository cleanup;
    private final MatchingService matching;
    private final OutboxService outbox;
    private final AdminActionLog adminLog;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> list(UserType type, AccountStatus status, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        long total = adminUsers.count(type, status);
        var content = adminUsers.search(type, status, pageSize, (long) pageIndex * pageSize);
        return new PageResponse<>(content, pageIndex, pageSize, total, (int) Math.ceil(total / (double) pageSize));
    }

    @Transactional
    public void changeStatus(UUID adminId, UUID userId, AccountStatus target, String reason) {
        if (target != AccountStatus.ACTIVE && target != AccountStatus.SUSPENDED && target != AccountStatus.BANNED) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Seuls ACTIVE, SUSPENDED et BANNED sont acceptés");
        }
        boolean restricting = target != AccountStatus.ACTIVE;
        String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
        if (restricting && cleanReason == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Un motif est obligatoire pour cette action");
        }

        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.getType() == UserType.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Le compte d'un administrateur ne peut pas être modifié");
        }
        if (!allowed(user.getStatus(), target)) {
            throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION,
                    "Passage de " + user.getStatus() + " à " + target + " impossible");
        }

        Instant now = clock.instant();
        users.updateStatus(userId, target, now);
        if (restricting) {
            refreshTokens.revokeAllForUser(userId); // plus de nouvelle session ; l'accès en cours expire en 15 min
            releaseOngoingActivity(user, now);
        }
        if (user.getType() == UserType.ASSOCIATION) {
            matching.refreshAssociation(userId); // ACTIVE : reçoit les dons proches ; sinon : retirée de l'index
        }
        adminLog.record(adminId, "SET_STATUS_" + target.name(), user.getType().name(), userId, cleanReason);
        log.info("Compte {} ({}) passé de {} à {} par {}", userId, user.getType(), user.getStatus(), target, adminId);
    }

    static boolean allowed(AccountStatus from, AccountStatus to) {
        return switch (from) {
            case ACTIVE -> to == AccountStatus.SUSPENDED || to == AccountStatus.BANNED;
            case SUSPENDED -> to == AccountStatus.ACTIVE || to == AccountStatus.BANNED;
            default -> false;
        };
    }

    /**
     * Donateur : ses dons en ligne sont annulés (et la réservation en cours avec). Association : ses réservations
     * en cours sont annulées et les dons reviennent sur la carte, sans pénalité de non-collecte.
     * Les événements reprennent ceux de l'annulation volontaire, que notification-service sait déjà traiter.
     */
    private void releaseOngoingActivity(User user, Instant now) {
        if (user.getType() == UserType.DONOR) {
            for (var d : cleanup.cancelDonorDonations(user.getId(), now)) {
                outbox.publish(Topics.DONATION_CANCELLED, d.donationId(),
                        new DonationCancelled(d.donationId(), d.donorId(), d.associationId(), "DONOR", null));
            }
        } else if (user.getType() == UserType.ASSOCIATION) {
            for (var r : cleanup.cancelAssociationReservations(user.getId(), now)) {
                outbox.publish(Topics.DONATION_CANCELLED, r.donationId(),
                        new DonationCancelled(r.donationId(), r.donorId(), user.getId(), "ASSOCIATION",
                                r.reservationId()));
            }
        }
    }
}
