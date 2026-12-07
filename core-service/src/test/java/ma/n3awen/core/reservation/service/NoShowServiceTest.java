package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.AdminEvents.AdminAlert;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserBlockService;
import org.junit.jupiter.api.Test;

class NoShowServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final Duration WINDOW = Duration.ofDays(30);
    private static final Duration REPEAT = Duration.ofDays(90);

    private final UUID association = UUID.randomUUID();
    private final UUID donation = UUID.randomUUID();

    private final ReservationReleaseRepository repository = mock(ReservationReleaseRepository.class);
    private final PointsService points = mock(PointsService.class);
    private final UserBlockService userBlocks = mock(UserBlockService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final NoShowService service = new NoShowService(repository, points, userBlocks, outbox,
            new N3awenProperties(null, null, null, null, null, null,
                    new N3awenProperties.Penalty(3, WINDOW, 20, Duration.ofHours(24), 3, REPEAT)));

    @Test
    void counts_the_last_30_days_when_the_association_was_never_penalized() {
        when(points.lastPenaltyAt(association)).thenReturn(Optional.empty());
        when(repository.countNoShows(association, NOW.minus(WINDOW))).thenReturn(2);

        assertThat(service.currentCount(association, NOW)).isEqualTo(2);
    }

    @Test
    void the_counter_restarts_after_the_last_penalty() {
        Instant penalty = NOW.minus(Duration.ofDays(2));
        when(points.lastPenaltyAt(association)).thenReturn(Optional.of(penalty));
        when(repository.countNoShows(association, penalty)).thenReturn(1);

        assertThat(service.currentCount(association, NOW)).isEqualTo(1);
        verify(repository, never()).countNoShows(association, NOW.minus(WINDOW));
    }

    @Test
    void a_penalty_older_than_the_window_changes_nothing() {
        when(points.lastPenaltyAt(association)).thenReturn(Optional.of(NOW.minus(Duration.ofDays(40))));
        when(repository.countNoShows(association, NOW.minus(WINDOW))).thenReturn(2);

        assertThat(service.currentCount(association, NOW)).isEqualTo(2);
    }

    @Test
    void below_the_threshold_nothing_happens() {
        assertThat(service.penalizeIfThresholdReached(association, donation, 2, NOW)).isFalse();

        verifyNoInteractions(points, userBlocks, outbox);
    }

    @Test
    void the_third_no_show_costs_20_points_and_blocks_for_24_hours() {
        when(points.penaltiesSince(association, NOW.minus(REPEAT))).thenReturn(1);

        assertThat(service.penalizeIfThresholdReached(association, donation, 3, NOW)).isTrue();

        Instant until = NOW.plus(Duration.ofHours(24));
        verify(points).penalize(association, donation, 20, NOW);
        verify(userBlocks).block(association, until, NOW);
        verify(outbox).publish(Topics.ASSOCIATION_BLOCKED, association,
                new AssociationBlocked(association, until, 20));
        verify(outbox, never()).publish(eq(Topics.ADMIN_ALERT), any(), any());
    }

    @Test
    void the_second_block_in_90_days_still_blocks_automatically() {
        when(points.penaltiesSince(association, NOW.minus(REPEAT))).thenReturn(2);

        service.penalizeIfThresholdReached(association, donation, 3, NOW);

        verify(userBlocks).block(association, NOW.plus(Duration.ofHours(24)), NOW);
        verify(outbox, never()).publish(eq(Topics.ADMIN_ALERT), any(), any());
    }

    @Test
    void the_third_block_in_90_days_alerts_the_admin_instead_of_blocking() {
        UUID admin = UUID.randomUUID();
        when(points.penaltiesSince(association, NOW.minus(REPEAT))).thenReturn(3);
        when(userBlocks.nameOf(association)).thenReturn("Association Al Amal");
        when(userBlocks.activeAdminIds()).thenReturn(List.of(admin));

        assertThat(service.penalizeIfThresholdReached(association, donation, 3, NOW)).isTrue();

        verify(points).penalize(association, donation, 20, NOW); // les points sont retirés quand même
        verify(userBlocks, never()).block(any(), any(), any());
        verify(outbox).publish(Topics.ADMIN_ALERT, association, new AdminAlert(NoShowService.REPEATED_BLOCKS,
                association, "Association Al Amal", 3, 90, List.of(admin)));
        verify(outbox, never()).publish(eq(Topics.ASSOCIATION_BLOCKED), any(), any());
    }
}
