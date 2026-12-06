package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationCancelRepository;
import ma.n3awen.core.reservation.repository.ReservationCancelRepository.Target;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReservationCancelServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private final ReservationCancelRepository repository = mock(ReservationCancelRepository.class);
    private final DonationStateService donationState = mock(DonationStateService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ReservationCancelService service =
            new ReservationCancelService(repository, donationState, outbox, clock);

    private final UUID reservationId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID associationId = UUID.randomUUID();
    private final UUID donorId = UUID.randomUUID();

    private void givenReservation(ReservationStatus status, Instant expiresAt) {
        when(repository.findForCancel(reservationId)).thenReturn(Optional.of(
                new Target(reservationId, donationId, associationId, donorId, status, expiresAt)));
    }

    private void givenActiveReservation() {
        givenReservation(ReservationStatus.ACTIVE, NOW.plusSeconds(600));
        when(repository.markCancelled(reservationId)).thenReturn(true);
        when(donationState.release(donationId, NOW)).thenReturn(Optional.of(donorId));
    }

    private static void assertCode(Throwable e, ErrorCode expected) {
        assertThat(e).isInstanceOfSatisfying(BusinessException.class, be -> assertThat(be.code()).isEqualTo(expected));
    }

    @Test
    void the_association_cancels_its_reservation_the_donation_comes_back_and_the_donor_is_told() {
        givenActiveReservation();

        service.cancel(associationId, reservationId);

        verify(repository).markCancelled(reservationId);
        verify(donationState).release(donationId, NOW);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donationId), data.capture());
        assertThat(data.getValue())
                .isEqualTo(new DonationCancelled(donationId, donorId, associationId, "ASSOCIATION", reservationId));
    }

    @Test
    void the_donor_cancels_the_reservation_of_their_donation_and_the_association_is_told() {
        givenActiveReservation();

        service.cancel(donorId, reservationId);

        verify(donationState).release(donationId, NOW);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donationId), data.capture());
        assertThat(data.getValue())
                .isEqualTo(new DonationCancelled(donationId, donorId, associationId, "DONOR", reservationId));
    }

    @Test
    void anyone_else_gets_404_and_nothing_is_written() {
        givenReservation(ReservationStatus.ACTIVE, NOW.plusSeconds(600));

        assertThatThrownBy(() -> service.cancel(UUID.randomUUID(), reservationId))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_FOUND));
        verify(repository, never()).markCancelled(any());
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void an_unknown_reservation_is_404() {
        when(repository.findForCancel(reservationId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancel(associationId, reservationId))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_FOUND));
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void a_reservation_that_is_not_active_cannot_be_cancelled_again() {
        for (ReservationStatus status : new ReservationStatus[] {ReservationStatus.COLLECTED,
                ReservationStatus.RELEASED, ReservationStatus.CANCELLED}) {
            givenReservation(status, NOW.plusSeconds(600));

            assertThatThrownBy(() -> service.cancel(associationId, reservationId))
                    .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_ACTIVE));
        }
        verify(repository, never()).markCancelled(any());
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void once_the_deadline_has_passed_the_reservation_is_left_to_the_release_job() {
        givenReservation(ReservationStatus.ACTIVE, NOW); // expiresAt == now : échu, la libération la comptera

        assertThatThrownBy(() -> service.cancel(associationId, reservationId))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_EXPIRED));
        verify(repository, never()).markCancelled(any());
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void a_donation_that_is_no_longer_reserved_stays_as_it_is_and_nothing_is_published() {
        givenReservation(ReservationStatus.ACTIVE, NOW.plusSeconds(600));
        when(repository.markCancelled(reservationId)).thenReturn(true);
        when(donationState.release(donationId, NOW)).thenReturn(Optional.empty());

        service.cancel(associationId, reservationId);

        verify(repository).markCancelled(reservationId);
        verifyNoInteractions(outbox);
    }

    @Test
    void a_reservation_changed_during_the_cancellation_is_an_error_and_nothing_is_published() {
        givenReservation(ReservationStatus.ACTIVE, NOW.plusSeconds(600));
        when(repository.markCancelled(reservationId)).thenReturn(false);

        assertThatThrownBy(() -> service.cancel(associationId, reservationId))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(donationState, outbox);
    }
}
