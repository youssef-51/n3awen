package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.reservation.dto.MyReservationResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.MyReservationsRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class MyReservationsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final MyReservationsRepository repository = mock(MyReservationsRepository.class);
    private final MyReservationsService service =
            new MyReservationsService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID associationId = UUID.randomUUID();

    private MyReservationResponse reservation(ReservationStatus status, Instant expiresAt) {
        return new MyReservationResponse(UUID.randomUUID(), UUID.randomUUID(), "Couscous", "Restaurant Al Baraka",
                new BigDecimal("12.50"), status, NOW.minusSeconds(900), expiresAt,
                status == ReservationStatus.COLLECTED ? NOW.minusSeconds(60) : null, null, false);
    }

    @Test
    void returns_the_page_and_the_total() {
        var collected = reservation(ReservationStatus.COLLECTED, NOW.plusSeconds(600));
        when(repository.findByAssociation(associationId, 20, 20)).thenReturn(List.of(collected));
        when(repository.countByAssociation(associationId)).thenReturn(41L);

        var page = service.list(associationId, 1, 20);

        assertThat(page.content()).containsExactly(collected);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(41);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void an_active_reservation_past_its_deadline_is_shown_as_released() {
        var overdue = reservation(ReservationStatus.ACTIVE, NOW);
        var open = reservation(ReservationStatus.ACTIVE, NOW.plusSeconds(1));
        when(repository.findByAssociation(associationId, 20, 0)).thenReturn(List.of(overdue, open));
        when(repository.countByAssociation(associationId)).thenReturn(2L);

        var page = service.list(associationId, 0, 20);

        assertThat(page.content().get(0).status()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(page.content().get(1).status()).isEqualTo(ReservationStatus.ACTIVE);
    }

    @Test
    void finished_reservations_keep_their_status() {
        var cancelled = reservation(ReservationStatus.CANCELLED, NOW.minusSeconds(10));
        var released = reservation(ReservationStatus.RELEASED, NOW.minusSeconds(10));
        when(repository.findByAssociation(associationId, 20, 0)).thenReturn(List.of(cancelled, released));
        when(repository.countByAssociation(associationId)).thenReturn(2L);

        assertThat(service.list(associationId, 0, 20).content()).containsExactly(cancelled, released.withCanDispute(true));
    }

    @Test
    void a_bad_page_or_size_is_a_validation_error_and_nothing_is_read() {
        for (int[] bad : new int[][] {{-1, 20}, {0, 0}, {0, 51}}) {
            assertThatThrownBy(() -> service.list(associationId, bad[0], bad[1]))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        }
        verify(repository, never()).findByAssociation(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void only_a_released_reservation_within_24h_of_its_deadline_can_be_disputed() {
        var recent = reservation(ReservationStatus.RELEASED, NOW.minusSeconds(3600));
        var lastMinute = reservation(ReservationStatus.RELEASED, NOW.minusSeconds(24 * 3600));
        var tooLate = reservation(ReservationStatus.RELEASED, NOW.minusSeconds(24 * 3600 + 1));
        var collected = reservation(ReservationStatus.COLLECTED, NOW.minusSeconds(3600));
        var active = reservation(ReservationStatus.ACTIVE, NOW.plusSeconds(600));
        var alreadyDisputed = new MyReservationResponse(UUID.randomUUID(), UUID.randomUUID(), "Pain", "Boulangerie",
                new BigDecimal("2"), ReservationStatus.RELEASED, NOW.minusSeconds(900), NOW.minusSeconds(60), null,
                "PENDING", false);
        when(repository.findByAssociation(associationId, 20, 0))
                .thenReturn(List.of(recent, lastMinute, tooLate, collected, active, alreadyDisputed));
        when(repository.countByAssociation(associationId)).thenReturn(6L);

        var content = service.list(associationId, 0, 20).content();

        assertThat(content).extracting(MyReservationResponse::canDispute)
                .containsExactly(true, true, false, false, false, false);
    }
}
