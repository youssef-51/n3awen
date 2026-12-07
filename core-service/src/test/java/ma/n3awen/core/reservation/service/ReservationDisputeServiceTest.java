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
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.gamification.service.PointsService.PenaltyCancellation;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationDisputeRepository;
import ma.n3awen.core.reservation.repository.ReservationDisputeRepository.Target;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.ReservationEvents.DisputeResolved;
import ma.n3awen.core.shared.event.ReservationEvents.ReservationDisputed;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserBlockService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReservationDisputeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private final ReservationDisputeRepository repository = mock(ReservationDisputeRepository.class);
    private final DonationStateService donationState = mock(DonationStateService.class);
    private final PointsService points = mock(PointsService.class);
    private final UserBlockService userBlocks = mock(UserBlockService.class);
    private final AdminActionLog adminLog = mock(AdminActionLog.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final ReservationDisputeService service = new ReservationDisputeService(repository, donationState,
            points, userBlocks, adminLog, outbox, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID reservationId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID associationId = UUID.randomUUID();
    private final UUID donorId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();

    private void givenReservation(ReservationStatus status, Instant expiresAt, String disputeStatus) {
        when(repository.findForUpdate(reservationId)).thenReturn(Optional.of(new Target(reservationId, donationId,
                "Couscous", donorId, associationId, "Association Al Amal", status, expiresAt, disputeStatus,
                "Nous étions là")));
    }

    private void assertRefused(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    // ---- dépôt de la réclamation

    @Test
    void the_association_disputes_a_released_reservation_and_the_donor_is_asked() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), null);

        service.open(associationId, reservationId, "  Nous étions là  ");

        verify(repository).markDisputed(reservationId, "Nous étions là", NOW);
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.RESERVATION_DISPUTED), eq(donationId), event.capture());
        assertThat(event.getValue()).isEqualTo(new ReservationDisputed(reservationId, donationId, "Couscous",
                donorId, associationId, "Association Al Amal"));
    }

    @Test
    void a_blank_reason_is_stored_as_null() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(60), null);

        service.open(associationId, reservationId, "   ");

        verify(repository).markDisputed(reservationId, null, NOW);
    }

    @Test
    void the_24_hour_window_runs_from_the_deadline() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(24 * 3600), null);
        service.open(associationId, reservationId, null); // pile 24 h : encore permis

        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(24 * 3600 + 1), null);
        assertRefused(() -> service.open(associationId, reservationId, null), ErrorCode.DISPUTE_WINDOW_CLOSED);
    }

    @Test
    void only_a_released_reservation_can_be_disputed() {
        for (ReservationStatus status : new ReservationStatus[] {ReservationStatus.ACTIVE,
                ReservationStatus.COLLECTED, ReservationStatus.CANCELLED}) {
            givenReservation(status, NOW.minusSeconds(60), null);
            assertRefused(() -> service.open(associationId, reservationId, null), ErrorCode.DISPUTE_NOT_ALLOWED);
        }
        verify(repository, never()).markDisputed(any(), any(), any());
    }

    @Test
    void a_reservation_is_disputed_only_once() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(60), "REJECTED");

        assertRefused(() -> service.open(associationId, reservationId, null), ErrorCode.DISPUTE_ALREADY_FILED);
        verifyNoInteractions(outbox);
    }

    @Test
    void another_association_gets_a_404_and_nothing_is_written() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(60), null);

        assertRefused(() -> service.open(UUID.randomUUID(), reservationId, null), ErrorCode.RESERVATION_NOT_FOUND);
        verifyNoInteractions(outbox);
    }

    // ---- réponse du donateur : réclamation acceptée

    @Test
    void when_the_donor_confirms_the_reservation_becomes_collected_and_the_penalty_is_cancelled() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");
        when(donationState.collectAfterDispute(donationId, NOW)).thenReturn(true);
        when(points.cancelPenalty(associationId, donationId, NOW.minusSeconds(3600), NOW))
                .thenReturn(Optional.of(new PenaltyCancellation(20, true)));

        service.respond(donorId, reservationId, true);

        verify(repository).markAccepted(reservationId, "DONOR", NOW);
        verify(userBlocks).liftBlockIfAny(associationId, NOW);
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.RESERVATION_DISPUTE_RESOLVED), eq(donationId), event.capture());
        assertThat(event.getValue()).isEqualTo(new DisputeResolved(reservationId, donationId, "Couscous", donorId,
                associationId, "ACCEPTED", "DONOR", true));
    }

    @Test
    void without_a_penalty_nothing_is_cancelled_and_no_block_is_lifted() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");
        when(donationState.collectAfterDispute(donationId, NOW)).thenReturn(true);
        when(points.cancelPenalty(any(), any(), any(), any())).thenReturn(Optional.empty());

        service.respond(donorId, reservationId, true);

        verify(repository).markAccepted(reservationId, "DONOR", NOW);
        verify(userBlocks, never()).liftBlockIfAny(any(), any());
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.RESERVATION_DISPUTE_RESOLVED), eq(donationId), event.capture());
        assertThat(((DisputeResolved) event.getValue()).penaltyCancelled()).isFalse();
    }

    @Test
    void an_older_penalty_is_cancelled_without_lifting_the_current_block() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");
        when(donationState.collectAfterDispute(donationId, NOW)).thenReturn(true);
        when(points.cancelPenalty(any(), any(), any(), any()))
                .thenReturn(Optional.of(new PenaltyCancellation(20, false)));

        service.respond(donorId, reservationId, true);

        verify(userBlocks, never()).liftBlockIfAny(any(), any());
    }

    @Test
    void the_dispute_cannot_be_accepted_when_someone_else_took_the_donation() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");
        when(donationState.collectAfterDispute(donationId, NOW)).thenReturn(false);

        assertRefused(() -> service.respond(donorId, reservationId, true), ErrorCode.DISPUTE_DONATION_TAKEN);
        verify(repository, never()).markAccepted(any(), any(), any());
        verifyNoInteractions(points, userBlocks, outbox);
    }

    // ---- réponse du donateur : refus

    @Test
    void when_the_donor_refuses_the_no_show_is_kept() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");

        service.respond(donorId, reservationId, false);

        verify(repository).markRejected(reservationId, "DONOR", NOW);
        verify(repository, never()).markAccepted(any(), any(), any());
        verifyNoInteractions(donationState, points, userBlocks);
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.RESERVATION_DISPUTE_RESOLVED), eq(donationId), event.capture());
        assertThat(event.getValue()).isEqualTo(new DisputeResolved(reservationId, donationId, "Couscous", donorId,
                associationId, "REJECTED", "DONOR", false));
    }

    @Test
    void only_the_donor_of_the_donation_can_answer() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");

        assertRefused(() -> service.respond(UUID.randomUUID(), reservationId, true),
                ErrorCode.RESERVATION_NOT_FOUND);
        verifyNoInteractions(outbox);
    }

    @Test
    void there_must_be_a_pending_dispute_to_answer() {
        for (String status : new String[] {null, "ACCEPTED", "REJECTED"}) {
            givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), status);
            assertRefused(() -> service.respond(donorId, reservationId, true), ErrorCode.NO_PENDING_DISPUTE);
        }
        verifyNoInteractions(outbox);
    }

    // ---- décision d'un administrateur

    @Test
    void an_admin_can_rule_for_the_association_and_the_action_is_logged() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");
        when(donationState.collectAfterDispute(donationId, NOW)).thenReturn(true);
        when(points.cancelPenalty(any(), any(), any(), any()))
                .thenReturn(Optional.of(new PenaltyCancellation(20, true)));

        service.resolveByAdmin(adminId, reservationId, true);

        verify(repository).markAccepted(reservationId, "ADMIN", NOW);
        verify(userBlocks).liftBlockIfAny(associationId, NOW);
        verify(adminLog).record(adminId, "ACCEPT_DISPUTE", "RESERVATION", reservationId, null);
    }

    @Test
    void an_admin_can_refuse_and_the_no_show_is_kept() {
        givenReservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600), "PENDING");

        service.resolveByAdmin(adminId, reservationId, false);

        verify(repository).markRejected(reservationId, "ADMIN", NOW);
        verify(adminLog).record(adminId, "REJECT_DISPUTE", "RESERVATION", reservationId, null);
        verifyNoInteractions(points, userBlocks);
    }

    @Test
    void an_unknown_reservation_is_a_404_for_the_admin() {
        when(repository.findForUpdate(reservationId)).thenReturn(Optional.empty());

        assertRefused(() -> service.resolveByAdmin(adminId, reservationId, true), ErrorCode.RESERVATION_NOT_FOUND);
        verifyNoInteractions(adminLog, outbox);
    }

    @Test
    void a_bad_page_or_size_is_a_validation_error() {
        for (int[] bad : new int[][] {{-1, 20}, {0, 0}, {0, 51}}) {
            assertRefused(() -> service.listPending(bad[0], bad[1]), ErrorCode.VALIDATION_ERROR);
        }
    }
}
