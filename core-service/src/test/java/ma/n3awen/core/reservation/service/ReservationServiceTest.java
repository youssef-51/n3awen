package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository.Row;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationReserved;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

class ReservationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final UserService userService = mock(UserService.class);
    private final DonationStateService donationState = mock(DonationStateService.class);
    private final ReservationRepository repository = mock(ReservationRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final UUID associationId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final UUID donorId = UUID.randomUUID();
    private final UUID key = UUID.randomUUID();

    private ReservationService service(Duration ttl) {
        var properties = new N3awenProperties(null, null, new N3awenProperties.Reservation(ttl, 3),
                null, null, null, null);
        return new ReservationService(userService, donationState, repository, outbox, passwordEncoder, properties,
                clock);
    }

    private void donationAvailable() {
        when(donationState.reserve(donationId, NOW)).thenReturn(donorId);
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
    }

    @Test
    void reserves_and_returns_a_six_digit_code_and_the_expiry_computed_from_the_ttl() {
        donationAvailable();

        var result = service(Duration.ofMinutes(15)).reserve(associationId, donationId, key);

        assertThat(result.created()).isTrue();
        var reservation = result.reservation();
        assertThat(reservation.status()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(reservation.donationId()).isEqualTo(donationId);
        assertThat(reservation.reservedAt()).isEqualTo(NOW);
        assertThat(reservation.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(reservation.pickupCode()).matches("\\d{6}");
        verify(repository).lockAssociation(associationId);
        verify(repository).insert(eq(reservation.id()), eq(donationId), eq(associationId), eq(key), eq("hash"),
                eq(NOW), eq(reservation.expiresAt()));
    }

    @Test
    void the_demo_profile_ttl_of_one_minute_is_applied() {
        donationAvailable();

        var result = service(Duration.ofMinutes(1)).reserve(associationId, donationId, key);

        assertThat(result.reservation().expiresAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void only_the_hash_of_the_code_is_stored() {
        donationAvailable();
        ArgumentCaptor<String> encoded = ArgumentCaptor.forClass(String.class);

        var result = service(Duration.ofMinutes(15)).reserve(associationId, donationId, key);

        verify(passwordEncoder).encode(encoded.capture());
        assertThat(encoded.getValue()).isEqualTo(result.reservation().pickupCode());
        verify(repository).insert(any(), any(), any(), any(), eq("hash"), any(), any());
    }

    @Test
    void publishes_donation_reserved_through_the_outbox() {
        donationAvailable();

        var result = service(Duration.ofMinutes(15)).reserve(associationId, donationId, key);

        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_RESERVED), eq(donationId), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationReserved(donationId, result.reservation().id(), donorId,
                associationId, result.reservation().expiresAt()));
    }

    @Test
    void replaying_the_same_key_returns_the_same_reservation_without_reserving_again() {
        var existing = new Row(UUID.randomUUID(), donationId, associationId, ReservationStatus.ACTIVE, NOW,
                NOW.plusSeconds(900));
        when(repository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        var result = service(Duration.ofMinutes(15)).reserve(associationId, donationId, key);

        assertThat(result.created()).isFalse();
        assertThat(result.reservation().id()).isEqualTo(existing.id());
        assertThat(result.reservation().pickupCode()).isNull(); // le code n'est donné qu'une fois
        verifyNoInteractions(donationState, outbox);
        verify(repository, never()).insert(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void a_key_already_used_for_another_donation_is_rejected() {
        var other = new Row(UUID.randomUUID(), UUID.randomUUID(), associationId, ReservationStatus.ACTIVE, NOW,
                NOW.plusSeconds(900));
        when(repository.findByIdempotencyKey(key)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service(Duration.ofMinutes(15)).reserve(associationId, donationId, key))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void a_key_used_by_another_association_is_rejected() {
        var other = new Row(UUID.randomUUID(), donationId, UUID.randomUUID(), ReservationStatus.ACTIVE, NOW,
                NOW.plusSeconds(900));
        when(repository.findByIdempotencyKey(key)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service(Duration.ofMinutes(15)).reserve(associationId, donationId, key))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    @Test
    void a_fourth_active_reservation_is_refused_and_the_donation_is_left_untouched() {
        when(repository.countActive(associationId, NOW)).thenReturn(3L);

        assertThatThrownBy(() -> service(Duration.ofMinutes(15)).reserve(associationId, donationId, key))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.TOO_MANY_ACTIVE_RESERVATIONS));
        verifyNoInteractions(donationState, outbox);
    }

    @Test
    void a_blocked_or_non_active_association_cannot_reserve() {
        doThrow(new BusinessException(ErrorCode.ASSOCIATION_BLOCKED, "bloquée", Map.of("blockedUntil", "2026-12-06T10:00:00Z")))
                .when(userService).requireCanReserve(associationId, NOW);

        assertThatThrownBy(() -> service(Duration.ofMinutes(15)).reserve(associationId, donationId, key))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_BLOCKED);
                    assertThat(e.details()).containsEntry("blockedUntil", "2026-12-06T10:00:00Z");
                });
        verifyNoInteractions(donationState, outbox, repository);
    }

    @Test
    void a_donation_that_is_no_longer_available_gives_409_and_nothing_is_written() {
        when(donationState.reserve(donationId, NOW))
                .thenThrow(new BusinessException(ErrorCode.DONATION_NOT_AVAILABLE));

        assertThatThrownBy(() -> service(Duration.ofMinutes(15)).reserve(associationId, donationId, key))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_AVAILABLE);
                    assertThat(e.code().status().value()).isEqualTo(409);
                });
        verify(repository, never()).insert(any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(outbox);
    }

    @Test
    void my_reservation_is_visible_only_to_its_association() {
        var row = new Row(UUID.randomUUID(), donationId, associationId, ReservationStatus.ACTIVE, NOW, NOW.plusSeconds(900));
        when(repository.findById(row.id())).thenReturn(Optional.of(row));
        var service = service(Duration.ofMinutes(15));

        assertThat(service.get(associationId, row.id()).expiresAt()).isEqualTo(row.expiresAt());
        assertThatThrownBy(() -> service.get(UUID.randomUUID(), row.id()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.RESERVATION_NOT_FOUND));
        assertThatThrownBy(() -> service.get(associationId, UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.RESERVATION_NOT_FOUND));
    }
}
