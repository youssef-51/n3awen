package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationResponse;
import ma.n3awen.core.donation.dto.UpdateDonationRequest;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.repository.DonationEditRepository;
import ma.n3awen.core.donation.repository.DonationEditRepository.OwnerAndStatus;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonationEditServiceTest {

    private final DonationEditRepository donations = mock(DonationEditRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);
    private final DonationEditService service = new DonationEditService(donations, outbox, clock);

    private final UUID donor = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID donationId = UUID.randomUUID();
    private final Instant expireAt = clock.instant().plus(Duration.ofHours(4));

    private UpdateDonationRequest request() {
        return new UpdateDonationRequest("  Couscous royal  ", 30, expireAt, DonationType.PLAT, null, null, null,
                List.of("GLUTEN", "LAIT"), null);
    }

    private void stubUpdate(Optional<DonationResponse> result) {
        when(donations.update(eq(donationId), eq(donor), any(), anyInt(), any(), any(), any(), any(), any(), any(),
                any(), any())).thenReturn(result);
    }

    private String allergensSent() {
        var captor = ArgumentCaptor.forClass(String.class);
        verify(donations).update(eq(donationId), eq(donor), any(), anyInt(), any(), any(), any(), any(), any(),
                captor.capture(), any(), any());
        return captor.getValue();
    }

    @Test
    void update_normalizes_the_allergens() {
        stubUpdate(Optional.of(new DonationResponse(donationId, "x", "PLAT", 1, BigDecimal.ONE, expireAt,
                "AVAILABLE", clock.instant())));

        service.update(donor, donationId, new UpdateDonationRequest("Couscous", 30, expireAt, null, null, null,
                null, List.of("lait", "Gluten", "LAIT"), null));

        assertThat(allergensSent()).isEqualTo("{LAIT,GLUTEN}");
    }

    @Test
    void an_empty_allergen_list_clears_the_allergens_while_an_absent_one_keeps_them() {
        stubUpdate(Optional.of(new DonationResponse(donationId, "x", "PLAT", 1, BigDecimal.ONE, expireAt,
                "AVAILABLE", clock.instant())));

        service.update(donor, donationId, new UpdateDonationRequest("Couscous", 30, expireAt, null, null, null,
                null, List.of(), null));

        assertThat(allergensSent()).isEqualTo("{}");
    }

    @Test
    void absent_allergens_are_sent_as_null_so_the_donation_keeps_its_own() {
        stubUpdate(Optional.of(new DonationResponse(donationId, "x", "PLAT", 1, BigDecimal.ONE, expireAt,
                "AVAILABLE", clock.instant())));

        service.update(donor, donationId, new UpdateDonationRequest("Couscous", 30, expireAt, null, null, null,
                null, null, null));

        assertThat(allergensSent()).isNull();
    }

    @Test
    void update_trims_the_title_and_sends_optional_fields_only_when_given() {
        var updated = new DonationResponse(donationId, "Couscous royal", "PLAT", 30, new BigDecimal("10"), expireAt,
                "AVAILABLE", clock.instant());
        stubUpdate(Optional.of(updated));

        var result = service.update(donor, donationId, request());

        assertThat(result).isSameAs(updated);
        verify(donations).update(donationId, donor, "Couscous royal", 30, expireAt, "PLAT", null, null, null,
                "{GLUTEN,LAIT}", null, clock.instant());
    }

    @Test
    void update_refuses_a_photo_key_that_does_not_belong_to_the_donor() {
        var foreign = new UpdateDonationRequest("Couscous", 30, expireAt, null, null, null, null, null,
                PhotoKeys.newKey(other));

        assertThatThrownBy(() -> service.update(donor, donationId, foreign)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(donations, never()).update(any(), any(), any(), anyInt(), any(), any(), any(), any(), any(), any(),
                any(), any());
    }

    @Test
    void update_of_a_reserved_donation_asks_to_cancel_the_reservation_first() {
        stubUpdate(Optional.empty());
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(donor, "RESERVED")));

        assertThatThrownBy(() -> service.update(donor, donationId, request()))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_EDITABLE);
                    assertThat(e.getMessage()).contains("annulez d'abord la réservation");
                });
    }

    @Test
    void update_of_a_donation_in_any_other_final_status_is_refused() {
        stubUpdate(Optional.empty());
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(donor, "COLLECTED")));

        assertThatThrownBy(() -> service.update(donor, donationId, request()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_EDITABLE));
    }

    @Test
    void an_available_donation_past_its_deadline_is_not_editable() {
        stubUpdate(Optional.empty());
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(donor, "AVAILABLE")));

        assertThatThrownBy(() -> service.update(donor, donationId, request()))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_EDITABLE);
                    assertThat(e.getMessage()).contains("expiré");
                });
    }

    @Test
    void another_donors_donation_looks_unknown() {
        stubUpdate(Optional.empty());
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(other, "AVAILABLE")));

        assertThatThrownBy(() -> service.update(donor, donationId, request()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
    }

    @Test
    void an_unknown_donation_is_not_found() {
        stubUpdate(Optional.empty());
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(donor, donationId, request()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
    }

    @Test
    void cancel_publishes_donation_cancelled_by_the_donor_without_any_association() {
        when(donations.cancel(donationId, donor, clock.instant())).thenReturn(true);

        service.cancel(donor, donationId);

        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donationId), event.capture());
        assertThat(event.getValue()).isEqualTo(new DonationCancelled(donationId, donor, null, "DONOR", null));
    }

    @Test
    void a_failed_cancel_publishes_nothing_and_explains_why() {
        when(donations.cancel(donationId, donor, clock.instant())).thenReturn(false);
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(donor, "RESERVED")));

        assertThatThrownBy(() -> service.cancel(donor, donationId))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_EDITABLE));
        verify(outbox, never()).publish(any(), any(), any());
    }

    @Test
    void cancelling_twice_is_refused_the_second_time() {
        when(donations.cancel(donationId, donor, clock.instant())).thenReturn(false);
        when(donations.findOwnerAndStatus(donationId)).thenReturn(Optional.of(new OwnerAndStatus(donor, "CANCELLED")));

        assertThatThrownBy(() -> service.cancel(donor, donationId))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_EDITABLE);
                    assertThat(e.getMessage()).contains("CANCELLED");
                });
    }
}
