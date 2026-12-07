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
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository;
import ma.n3awen.core.reservation.repository.ReservationReleaseRepository.Released;
import ma.n3awen.core.shared.event.DonationEvents.DonationReleased;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReservationReleaseServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    private final ReservationReleaseRepository repository = mock(ReservationReleaseRepository.class);
    private final DonationStateService donationState = mock(DonationStateService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final NoShowService noShows = mock(NoShowService.class);
    private final MutableClock clock = new MutableClock(T0);
    private final ReservationReleaseService service = new ReservationReleaseService(repository, donationState, outbox,
            noShows, clock);

    private Released released() {
        return new Released(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    void releases_each_expired_reservation_and_publishes_donation_released_with_the_no_show_count() {
        var first = released();
        var second = released();
        UUID donor = UUID.randomUUID();
        when(repository.releaseExpired(T0, ReservationReleaseService.BATCH_SIZE)).thenReturn(List.of(first, second));
        when(donationState.release(first.donationId(), T0)).thenReturn(Optional.of(donor));
        when(donationState.release(second.donationId(), T0)).thenReturn(Optional.of(donor));
        when(noShows.currentCount(first.associationId(), T0)).thenReturn(2);
        when(noShows.currentCount(second.associationId(), T0)).thenReturn(1);

        int count = service.releaseExpiredReservations();

        assertThat(count).isEqualTo(2);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_RELEASED), eq(first.donationId()), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationReleased(first.donationId(), first.reservationId(), donor,
                first.associationId(), 2));
        verify(outbox).publish(eq(Topics.DONATION_RELEASED), eq(second.donationId()), any(DonationReleased.class));
        // Le seuil est vérifié pour chaque libération avec le compteur courant
        verify(noShows).penalizeIfThresholdReached(first.associationId(), first.donationId(), 2, T0);
        verify(noShows).penalizeIfThresholdReached(second.associationId(), second.donationId(), 1, T0);
    }

    @Test
    void the_event_keeps_the_threshold_count_when_the_penalty_applies() {
        var reservation = released();
        UUID donor = UUID.randomUUID();
        when(repository.releaseExpired(T0, ReservationReleaseService.BATCH_SIZE)).thenReturn(List.of(reservation));
        when(donationState.release(reservation.donationId(), T0)).thenReturn(Optional.of(donor));
        when(noShows.currentCount(reservation.associationId(), T0)).thenReturn(3);
        when(noShows.penalizeIfThresholdReached(reservation.associationId(), reservation.donationId(), 3, T0))
                .thenReturn(true);

        service.releaseExpiredReservations();

        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_RELEASED), eq(reservation.donationId()), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationReleased(reservation.donationId(),
                reservation.reservationId(), donor, reservation.associationId(), 3));
    }

    @Test
    void a_donation_that_is_no_longer_reserved_is_not_republished() {
        var reservation = released();
        when(repository.releaseExpired(any(), any(Integer.class))).thenReturn(List.of(reservation));
        when(donationState.release(reservation.donationId(), T0)).thenReturn(Optional.empty());

        int count = service.releaseExpiredReservations();

        assertThat(count).isEqualTo(1); // la réservation est quand même libérée
        verify(outbox, never()).publish(any(), any(), any());
        // C'est quand même une non-collecte de l'association : le seuil est vérifié
        verify(noShows).penalizeIfThresholdReached(eq(reservation.associationId()), eq(reservation.donationId()),
                any(Integer.class), eq(T0));
    }

    @Test
    void does_nothing_when_no_reservation_is_overdue() {
        when(repository.releaseExpired(any(), any(Integer.class))).thenReturn(List.of());

        assertThat(service.releaseExpiredReservations()).isZero();

        verifyNoInteractions(donationState, outbox, noShows);
    }

    @Test
    void uses_the_injected_clock_so_time_can_be_advanced_without_waiting() {
        when(repository.releaseExpired(any(), any(Integer.class))).thenReturn(List.of());

        service.releaseExpiredReservations();
        clock.advance(Duration.ofSeconds(61));
        service.releaseExpiredReservations();

        verify(repository).releaseExpired(T0, ReservationReleaseService.BATCH_SIZE);
        verify(repository).releaseExpired(T0.plusSeconds(61), ReservationReleaseService.BATCH_SIZE);
    }
}
