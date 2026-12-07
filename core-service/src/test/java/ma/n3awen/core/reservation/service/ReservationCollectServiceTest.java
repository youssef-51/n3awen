package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationCollection;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.gamification.dto.CollectionPoints;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository.Target;
import ma.n3awen.core.shared.event.DonationEvents.DonationCollected;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

class ReservationCollectServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final ReservationCollectRepository repository = mock(ReservationCollectRepository.class);
    private final DonationStateService donationState = mock(DonationStateService.class);
    private final PointsService points = mock(PointsService.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final QrTokenService qrTokens = new QrTokenService("0123456789abcdef0123456789abcdef");
    private final OutboxService outbox = mock(OutboxService.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ReservationCollectService service =
            new ReservationCollectService(repository, donationState, points, passwordEncoder, qrTokens, outbox, clock);

    private final UUID donorId = UUID.randomUUID();
    private final UUID reservationId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID associationId = UUID.randomUUID();

    private Target target(ReservationStatus status, Instant expiresAt, int failedAttempts, Instant lockedUntil) {
        return new Target(reservationId, donationId, associationId, donorId, status, expiresAt, "hash",
                failedAttempts, lockedUntil);
    }

    private Target activeTarget() {
        return target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 0, null);
    }

    private void givenReservation(Target target) {
        when(repository.findForCollect(reservationId)).thenReturn(Optional.of(target));
    }

    private void givenCodeIs(boolean correct) {
        when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(correct);
    }

    private void givenPointsCredited(int donor, int association) {
        when(points.creditCollection(eq(donorId), eq(associationId), eq(donationId), any(), eq(NOW)))
                .thenReturn(new CollectionPoints(donor, association));
    }

    private static void assertCode(Throwable e, ErrorCode expected) {
        assertThat(e).isInstanceOfSatisfying(BusinessException.class, be -> assertThat(be.code()).isEqualTo(expected));
    }

    @Test
    void the_right_code_collects_the_reservation_and_the_donation_and_publishes_donation_collected() {
        givenReservation(activeTarget());
        givenCodeIs(true);
        when(donationState.collect(donationId, NOW))
                .thenReturn(Optional.of(new DonationCollection(donorId, new BigDecimal("12.50"))));
        when(repository.markCollected(reservationId, NOW)).thenReturn(true);
        givenPointsCredited(125, 63);

        var response = service.collect(donorId, reservationId, "482915");

        assertThat(response.reservationId()).isEqualTo(reservationId);
        assertThat(response.weightKg()).isEqualByComparingTo("12.50");
        assertThat(response.pointsDonor()).isEqualTo(125);
        assertThat(response.pointsAssociation()).isEqualTo(63);
        verify(points).creditCollection(donorId, associationId, donationId, new BigDecimal("12.50"), NOW);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_COLLECTED), eq(donationId), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationCollected(donationId, reservationId, donorId,
                associationId, new BigDecimal("12.50"), 125, 63));
    }

    @Test
    void a_wrong_code_counts_one_attempt_and_says_how_many_are_left() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 1, null));
        givenCodeIs(false);

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "000000"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.INVALID_PICKUP_CODE);
                    assertThat(e.code().status().value()).isEqualTo(422);
                    assertThat(e.details()).containsEntry("attemptsLeft", 3);
                });
        verify(repository).recordFailedAttempt(reservationId, 2, null);
        verifyNoInteractions(donationState, outbox, points);
    }

    @Test
    void the_fifth_wrong_code_in_a_row_locks_the_confirmation_for_five_minutes() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 4, null));
        givenCodeIs(false);
        Instant lockedUntil = NOW.plus(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "000000"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.INVALID_PICKUP_CODE);
                    assertThat(e.details()).containsEntry("attemptsLeft", 0)
                            .containsEntry("lockedUntil", lockedUntil.toString());
                });
        verify(repository).recordFailedAttempt(reservationId, 0, lockedUntil);
    }

    @Test
    void while_locked_even_the_right_code_is_refused_with_429_and_is_not_checked() {
        Instant lockedUntil = NOW.plusSeconds(120);
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 0, lockedUntil));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.PICKUP_CODE_LOCKED);
                    assertThat(e.code().status().value()).isEqualTo(429);
                    assertThat(e.details()).containsEntry("lockedUntil", lockedUntil.toString());
                });
        verifyNoInteractions(passwordEncoder, donationState, outbox, points);
        verify(repository, never()).recordFailedAttempt(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void once_the_lock_has_ended_the_code_is_checked_again() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 0, NOW.minusSeconds(1)));
        givenCodeIs(true);
        when(donationState.collect(donationId, NOW))
                .thenReturn(Optional.of(new DonationCollection(donorId, BigDecimal.ONE)));
        when(repository.markCollected(reservationId, NOW)).thenReturn(true);
        givenPointsCredited(10, 5);

        assertThat(service.collect(donorId, reservationId, "482915").reservationId()).isEqualTo(reservationId);
    }

    @Test
    void a_code_after_expiry_is_refused_even_if_it_is_the_right_one() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW, 0, null)); // expiresAt == now : échu

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_EXPIRED));
        verifyNoInteractions(passwordEncoder, donationState, outbox, points);
    }

    private String validToken() {
        return qrTokens.issue(reservationId, NOW.plusSeconds(600), "hash");
    }

    @Test
    void the_right_qr_token_collects_like_the_right_code_without_checking_a_code() {
        givenReservation(activeTarget());
        when(donationState.collect(donationId, NOW))
                .thenReturn(Optional.of(new DonationCollection(donorId, new BigDecimal("12.50"))));
        when(repository.markCollected(reservationId, NOW)).thenReturn(true);
        givenPointsCredited(125, 63);

        var response = service.collect(donorId, reservationId, null, validToken());

        assertThat(response.reservationId()).isEqualTo(reservationId);
        verify(outbox).publish(eq(Topics.DONATION_COLLECTED), eq(donationId), any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void a_forged_qr_token_counts_one_attempt_and_says_how_many_are_left() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 1, null));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, reservationId + ".forged"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.INVALID_QR_TOKEN);
                    assertThat(e.code().status().value()).isEqualTo(422);
                    assertThat(e.details()).containsEntry("attemptsLeft", 3);
                });
        verify(repository).recordFailedAttempt(reservationId, 2, null);
        verifyNoInteractions(donationState, outbox, points);
    }

    @Test
    void a_token_issued_for_another_reservation_is_refused() {
        givenReservation(activeTarget());
        String other = qrTokens.issue(UUID.randomUUID(), NOW.plusSeconds(600), "hash");

        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, other))
                .satisfies(e -> assertCode(e, ErrorCode.INVALID_QR_TOKEN));
        verifyNoInteractions(donationState, outbox, points);
    }

    @Test
    void the_fifth_bad_qr_token_in_a_row_locks_the_confirmation_for_five_minutes() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW.plusSeconds(600), 4, null));
        Instant lockedUntil = NOW.plus(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, "n'importe quoi"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.INVALID_QR_TOKEN);
                    assertThat(e.details()).containsEntry("attemptsLeft", 0)
                            .containsEntry("lockedUntil", lockedUntil.toString());
                });
        verify(repository).recordFailedAttempt(reservationId, 0, lockedUntil);
    }

    @Test
    void a_qr_token_after_expiry_or_once_collected_is_refused_even_if_it_is_valid() {
        givenReservation(target(ReservationStatus.ACTIVE, NOW, 0, null));
        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, validToken()))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_EXPIRED));

        givenReservation(target(ReservationStatus.COLLECTED, NOW.plusSeconds(600), 0, null));
        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, validToken()))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_ACTIVE));
        verifyNoInteractions(donationState, outbox, points);
    }

    @Test
    void a_request_needs_exactly_one_of_code_or_qr_token() {
        assertThatThrownBy(() -> service.collect(donorId, reservationId, null, null))
                .satisfies(e -> assertCode(e, ErrorCode.VALIDATION_ERROR));
        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915", validToken()))
                .satisfies(e -> assertCode(e, ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(repository, passwordEncoder, donationState, outbox, points);
    }

    @Test
    void a_code_only_works_once() {
        givenReservation(target(ReservationStatus.COLLECTED, NOW.plusSeconds(600), 0, null));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_ACTIVE));
        verifyNoInteractions(passwordEncoder, donationState, outbox, points);
    }

    @Test
    void a_released_or_cancelled_reservation_cannot_be_collected() {
        for (ReservationStatus status : new ReservationStatus[] {ReservationStatus.RELEASED, ReservationStatus.CANCELLED}) {
            givenReservation(target(status, NOW.plusSeconds(600), 0, null));
            assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                    .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_ACTIVE));
        }
    }

    @Test
    void another_donor_or_an_unknown_reservation_is_404() {
        givenReservation(activeTarget());

        assertThatThrownBy(() -> service.collect(UUID.randomUUID(), reservationId, "482915"))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_FOUND));
        assertThatThrownBy(() -> service.collect(donorId, UUID.randomUUID(), "482915"))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_FOUND));
        verifyNoInteractions(passwordEncoder, donationState, outbox, points);
    }

    @Test
    void a_donation_that_is_no_longer_reserved_cannot_be_collected_and_nothing_is_written() {
        givenReservation(activeTarget());
        givenCodeIs(true);
        when(donationState.collect(donationId, NOW)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                .satisfies(e -> assertCode(e, ErrorCode.RESERVATION_NOT_ACTIVE));
        verify(repository, never()).markCollected(any(), any());
        verifyNoInteractions(outbox, points);
    }

    @Test
    void if_crediting_the_points_fails_nothing_is_published() {
        givenReservation(activeTarget());
        givenCodeIs(true);
        when(donationState.collect(donationId, NOW))
                .thenReturn(Optional.of(new DonationCollection(donorId, new BigDecimal("5"))));
        when(repository.markCollected(reservationId, NOW)).thenReturn(true);
        when(points.creditCollection(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("points impossibles"));

        assertThatThrownBy(() -> service.collect(donorId, reservationId, "482915"))
                .isInstanceOf(IllegalStateException.class); // l'exception annule la transaction : rien n'est collecté
        verifyNoInteractions(outbox);
    }
}
