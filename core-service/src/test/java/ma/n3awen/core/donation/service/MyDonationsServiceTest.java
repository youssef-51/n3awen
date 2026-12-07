package ma.n3awen.core.donation.service;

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
import ma.n3awen.core.donation.dto.MyDonationResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.repository.MyDonationsRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class MyDonationsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final MyDonationsRepository repository = mock(MyDonationsRepository.class);
    private final MyDonationsService service =
            new MyDonationsService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID donorId = UUID.randomUUID();

    private MyDonationResponse donation(DonationStatus status, Instant expireAt, UUID reservationId) {
        return new MyDonationResponse(UUID.randomUUID(), "Couscous", DonationType.PLAT, 10, new BigDecimal("5.00"),
                expireAt, status, NOW.minusSeconds(3600), null, List.of(), reservationId, reservationId == null ? null : NOW.plusSeconds(300),
                reservationId == null ? null : "Association Al Amal", null, null, null);
    }

    @Test
    void returns_the_page_with_the_reservation_to_confirm_and_the_total() {
        var reserved = donation(DonationStatus.RESERVED, NOW.plusSeconds(7200), UUID.randomUUID());
        when(repository.findByDonor(donorId, 20, 20)).thenReturn(List.of(reserved));
        when(repository.countByDonor(donorId)).thenReturn(41L);

        var page = service.list(donorId, 1, 20);

        assertThat(page.content()).containsExactly(reserved);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(41);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void an_available_donation_past_its_deadline_is_shown_as_expired() {
        var late = donation(DonationStatus.AVAILABLE, NOW.minusSeconds(60), null);
        var fine = donation(DonationStatus.AVAILABLE, NOW.plusSeconds(60), null);
        when(repository.findByDonor(donorId, 20, 0)).thenReturn(List.of(late, fine));

        var page = service.list(donorId, 0, 20);

        assertThat(page.content()).extracting(MyDonationResponse::status)
                .containsExactly(DonationStatus.EXPIRED, DonationStatus.AVAILABLE);
    }

    @Test
    void an_empty_list_has_zero_pages() {
        when(repository.findByDonor(donorId, 20, 0)).thenReturn(List.of());
        when(repository.countByDonor(donorId)).thenReturn(0L);

        var page = service.list(donorId, 0, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalPages()).isZero();
    }

    @Test
    void invalid_paging_is_rejected_before_reading() {
        for (int[] bad : new int[][] {{-1, 20}, {0, 0}, {0, 51}}) {
            assertThatThrownBy(() -> service.list(donorId, bad[0], bad[1]))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        }
        verify(repository, never()).findByDonor(donorId, 0, 0);
    }
}
