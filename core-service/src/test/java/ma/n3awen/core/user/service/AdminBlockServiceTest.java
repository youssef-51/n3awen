package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.support.MutableClock;
import ma.n3awen.core.user.repository.UserBlockRepository.Blocked;
import org.junit.jupiter.api.Test;

class AdminBlockServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private final UserBlockService userBlocks = mock(UserBlockService.class);
    private final PointsService points = mock(PointsService.class);
    private final AdminActionLog adminLog = mock(AdminActionLog.class);
    private final AdminBlockService service = new AdminBlockService(userBlocks, points, adminLog,
            new N3awenProperties(null, null, null, null, null, null,
                    new N3awenProperties.Penalty(3, Duration.ofDays(30), 20, Duration.ofHours(24), 3,
                            Duration.ofDays(90))),
            new MutableClock(NOW));

    @Test
    void lists_blocked_associations_with_their_blocks_over_the_last_90_days() {
        UUID id = UUID.randomUUID();
        Instant until = NOW.plus(Duration.ofHours(5));
        when(userBlocks.listBlocked(NOW)).thenReturn(List.of(new Blocked(id, "Al Amal", until)));
        when(points.penaltiesSince(id, NOW.minus(Duration.ofDays(90)))).thenReturn(2);

        var list = service.listBlocked();

        assertThat(list).hasSize(1);
        assertThat(list.get(0).id()).isEqualTo(id);
        assertThat(list.get(0).name()).isEqualTo("Al Amal");
        assertThat(list.get(0).blockedUntil()).isEqualTo(until);
        assertThat(list.get(0).recentBlocks()).isEqualTo(2);
    }

    @Test
    void lifting_a_block_is_recorded_in_the_admin_log() {
        UUID admin = UUID.randomUUID();
        UUID association = UUID.randomUUID();

        service.unblock(admin, association);

        verify(userBlocks).unblock(association, NOW);
        verify(adminLog).record(admin, "UNBLOCK_ASSOCIATION", "ASSOCIATION", association, null);
    }

    @Test
    void nothing_is_logged_when_the_association_was_not_blocked() {
        UUID association = UUID.randomUUID();
        doThrow(new BusinessException(ErrorCode.ASSOCIATION_NOT_BLOCKED)).when(userBlocks).unblock(association, NOW);

        assertThatThrownBy(() -> service.unblock(UUID.randomUUID(), association))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_NOT_BLOCKED));
        verify(adminLog, never()).record(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }
}
