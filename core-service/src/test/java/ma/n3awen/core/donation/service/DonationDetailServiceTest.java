package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.repository.DonationDetailRepository;
import ma.n3awen.core.donation.repository.DonationDetailRepository.Found;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.service.UserService;
import org.junit.jupiter.api.Test;

class DonationDetailServiceTest {

    private final UserService userService = mock(UserService.class);
    private final DonationDetailRepository repository = mock(DonationDetailRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private final DonationDetailService service = new DonationDetailService(userService, repository, clock);

    private final UUID viewerId = UUID.randomUUID();
    private final UUID donorId = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();

    private Found found(DonationStatus status, Instant expireAt, boolean reservedByMe, String phone) {
        var detail = new DonationDetailResponse(donationId, "Couscous", DonationType.PLAT, 20, new BigDecimal("10.00"),
                expireAt, status, Instant.parse("2026-12-04T08:00:00Z"), null, null, List.of("GLUTEN"), null,
                31.63, -8.0, 1.2, "Restaurant Médina", phone, reservedByMe);
        return new Found(detail, donorId);
    }

    private Instant inTwoHours() {
        return clock.instant().plusSeconds(7200);
    }

    @Test
    void non_active_association_gets_403_and_nothing_is_read() {
        doThrow(new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE)).when(userService).requireActiveAssociation(viewerId);

        assertThatThrownBy(() -> service.get(viewerId, UserType.ASSOCIATION, donationId, null, null))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code().status().value()).isEqualTo(403));
        verify(repository, never()).find(any(), any(), any(), any());
    }

    @Test
    void active_association_sees_an_available_donation_without_the_donor_phone() {
        when(repository.find(donationId, viewerId, 31.6, -8.0))
                .thenReturn(Optional.of(found(DonationStatus.AVAILABLE, inTwoHours(), false, null)));

        var result = service.get(viewerId, UserType.ASSOCIATION, donationId, 31.6, -8.0);

        assertThat(result.title()).isEqualTo("Couscous");
        assertThat(result.donorPhone()).isNull();
        assertThat(result.reservedByMe()).isFalse();
        verify(userService).requireActiveAssociation(viewerId);
    }

    @Test
    void association_that_reserved_the_donation_gets_the_donor_phone() {
        when(repository.find(eq(donationId), eq(viewerId), any(), any()))
                .thenReturn(Optional.of(found(DonationStatus.RESERVED, inTwoHours(), true, "+212600000001")));

        var result = service.get(viewerId, UserType.ASSOCIATION, donationId, null, null);

        assertThat(result.donorPhone()).isEqualTo("+212600000001");
        assertThat(result.reservedByMe()).isTrue();
    }

    @Test
    void unknown_donation_is_404() {
        when(repository.find(any(), any(), any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(viewerId, UserType.ASSOCIATION, donationId, null, null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
    }

    @Test
    void hidden_donation_is_404_for_an_association_but_visible_to_an_admin() {
        when(repository.find(any(), any(), any(), any()))
                .thenReturn(Optional.of(found(DonationStatus.HIDDEN, inTwoHours(), false, null)));

        assertThatThrownBy(() -> service.get(viewerId, UserType.ASSOCIATION, donationId, null, null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
        assertThat(service.get(viewerId, UserType.ADMIN, donationId, null, null).status()).isEqualTo(DonationStatus.HIDDEN);
    }

    @Test
    void donor_sees_only_his_own_donation() {
        when(repository.find(any(), any(), any(), any()))
                .thenReturn(Optional.of(found(DonationStatus.AVAILABLE, inTwoHours(), false, null)));

        assertThatThrownBy(() -> service.get(viewerId, UserType.DONOR, donationId, null, null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
        assertThat(service.get(donorId, UserType.DONOR, donationId, null, null).title()).isEqualTo("Couscous");
        verify(userService, never()).requireActiveAssociation(any());
    }

    @Test
    void available_donation_past_its_deadline_is_reported_as_expired() {
        when(repository.find(any(), any(), any(), any()))
                .thenReturn(Optional.of(found(DonationStatus.AVAILABLE, clock.instant().minusSeconds(60), false, null)));

        assertThat(service.get(viewerId, UserType.ASSOCIATION, donationId, null, null).status())
                .isEqualTo(DonationStatus.EXPIRED);
    }

    @Test
    void lat_without_lng_or_out_of_range_position_is_rejected() {
        assertThatThrownBy(() -> service.get(viewerId, UserType.ASSOCIATION, donationId, 31.6, null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        assertThatThrownBy(() -> service.get(viewerId, UserType.ASSOCIATION, donationId, 95.0, 0.0))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }
}
