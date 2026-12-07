package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.user.dto.BlockedAssociationResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** « Blocages » du back-office (N3W-28) : voir les associations bloquées et lever un blocage avant terme. */
@Service
@RequiredArgsConstructor
public class AdminBlockService {

    private final UserBlockService userBlocks;
    private final PointsService points;
    private final AdminActionLog adminLog;
    private final N3awenProperties properties;
    private final Clock clock;

    /** Associations bloquées, avec leur nombre de blocages sur 90 jours (la récidive saute aux yeux). */
    @Transactional(readOnly = true)
    public List<BlockedAssociationResponse> listBlocked() {
        Instant now = clock.instant();
        Instant since = now.minus(properties.penalty().repeatWindow());
        return userBlocks.listBlocked(now).stream()
                .map(b -> new BlockedAssociationResponse(b.id(), b.name(), b.blockedUntil(),
                        points.penaltiesSince(b.id(), since)))
                .toList();
    }

    /** Lève le blocage ; l'action est inscrite au journal d'administration. */
    @Transactional
    public void unblock(UUID adminId, UUID associationId) {
        userBlocks.unblock(associationId, clock.instant());
        adminLog.record(adminId, "UNBLOCK_ASSOCIATION", "ASSOCIATION", associationId, null);
    }
}
