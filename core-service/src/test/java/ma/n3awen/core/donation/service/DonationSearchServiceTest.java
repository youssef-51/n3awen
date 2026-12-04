package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.dto.DonationSearchCriteria;
import ma.n3awen.core.donation.repository.DonationSearchRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.service.UserService;
import org.junit.jupiter.api.Test;

class DonationSearchServiceTest {

    private final UserService userService = mock(UserService.class);
    private final DonationSearchRepository repository = mock(DonationSearchRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final DonationSearchService service = new DonationSearchService(userService, repository, clock, meters);

    private final UUID associationId = UUID.randomUUID();

    private DonationSearchCriteria criteria(int radiusKm, boolean urgent, int page, int size) {
        return new DonationSearchCriteria(31.63, -8.0, radiusKm, null, urgent, "distance", page, size);
    }

    @Test
    void non_active_association_gets_403_and_nothing_is_searched() {
        doThrow(new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE)).when(userService).requireActiveAssociation(associationId);

        assertThatThrownBy(() -> service.search(associationId, criteria(5, false, 0, 20)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code().status().value()).isEqualTo(403));
        verify(repository, never()).search(any(), any(), any());
    }

    @Test
    void builds_page_with_total_pages_and_records_a_metric() {
        var c = criteria(5, false, 1, 20);
        when(repository.search(eq(c), eq(clock.instant()), isNull())).thenReturn(List.<DonationDetailResponse>of());
        when(repository.count(eq(c), eq(clock.instant()), isNull())).thenReturn(45L);

        var page = service.search(associationId, c);

        assertThat(page.totalElements()).isEqualTo(45);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.page()).isEqualTo(1);
        assertThat(meters.get("n3awen.donations.search").timer().count()).isEqualTo(1);
    }

    @Test
    void urgent_filter_looks_one_hour_ahead() {
        var c = criteria(5, true, 0, 20);
        when(repository.count(any(), any(), any())).thenReturn(0L);

        service.search(associationId, c);

        verify(repository).search(c, clock.instant(), clock.instant().plusSeconds(3600));
    }

    @Test
    void rejects_invalid_parameters() {
        for (DonationSearchCriteria bad : List.of(
                criteria(0, false, 0, 20), criteria(51, false, 0, 20),
                criteria(5, false, -1, 20), criteria(5, false, 0, 0), criteria(5, false, 0, 51),
                new DonationSearchCriteria(95, -8, 5, null, false, "distance", 0, 20),
                new DonationSearchCriteria(31.6, -8, 5, null, false, "prix", 0, 20))) {
            assertThatThrownBy(() -> service.search(associationId, bad))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        }
    }
}
