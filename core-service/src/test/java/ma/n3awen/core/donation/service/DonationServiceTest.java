package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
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
import java.util.UUID;
import ma.n3awen.core.donation.dto.CreateDonationRequest;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.repository.DonationRepository;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationCreated;
import ma.n3awen.core.shared.event.DonationEvents.RecipientDistance;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.GeoPoint;
import ma.n3awen.core.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonationServiceTest {

    private final DonationRepository donations = mock(DonationRepository.class);
    private final UserService userService = mock(UserService.class);
    private final MatchingService matching = mock(MatchingService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC);
    private final N3awenProperties props = new N3awenProperties("http://localhost", null, null,
            new N3awenProperties.Matching(5, 10, Duration.ofMinutes(10)), null, null, null);
    private final DonationService service = new DonationService(donations, userService, matching, outbox, props, clock);

    private final UUID donorId = UUID.randomUUID();

    private CreateDonationRequest request(BigDecimal weight) {
        return new CreateDonationRequest("Couscous", 20, clock.instant().plus(Duration.ofHours(3)), true,
                null, weight, null, null, List.of("GLUTEN"), null);
    }

    @Test
    void create_refuses_a_photo_key_that_does_not_belong_to_the_donor() {
        var foreign = new CreateDonationRequest("Couscous", 20, clock.instant().plus(Duration.ofHours(3)), true,
                null, null, null, null, null, PhotoKeys.newKey(UUID.randomUUID()));

        assertThatThrownBy(() -> service.create(donorId, foreign)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(donations, never()).insert(any(), any(), any(), any(), any(), anyInt(), any(), any(), any(), any(),
                anyDouble(), anyDouble(), any(), anyInt(), any());
    }

    @Test
    void create_keeps_the_photo_key_of_the_donors_own_upload() {
        var position = new GeoPoint(31.63, -8.0);
        when(userService.requireActiveDonorLocation(donorId)).thenReturn(position);
        when(matching.findRecipients(position, 5)).thenReturn(List.of());
        String key = PhotoKeys.newKey(donorId);
        var own = new CreateDonationRequest("Couscous", 20, clock.instant().plus(Duration.ofHours(3)), true,
                null, null, null, null, null, key);

        var res = service.create(donorId, own);

        verify(donations).insert(eq(res.id()), eq(donorId), any(), any(), any(), anyInt(), any(), any(), any(),
                eq(key), anyDouble(), anyDouble(), any(), anyInt(), any());
    }

    @Test
    void create_stores_the_storage_and_the_allergens_normalized_and_without_duplicates() {
        var position = new GeoPoint(31.63, -8.0);
        when(userService.requireActiveDonorLocation(donorId)).thenReturn(position);
        when(matching.findRecipients(position, 5)).thenReturn(List.of());
        var req = new CreateDonationRequest("Couscous", 20, clock.instant().plus(Duration.ofHours(3)), true,
                null, null, null, ma.n3awen.core.donation.model.StorageType.CHAUD,
                List.of("gluten", "Lait", "GLUTEN"), null);

        var res = service.create(donorId, req);

        verify(donations).insert(eq(res.id()), eq(donorId), eq("Couscous"), any(), any(), eq(20), any(),
                eq("CHAUD"), eq("{GLUTEN,LAIT}"), any(), anyDouble(), anyDouble(), any(), anyInt(), any());
    }

    @Test
    void create_inserts_donation_and_outbox_event_with_defaults() {
        var position = new GeoPoint(31.63, -8.0);
        var near = UUID.randomUUID();
        var far = UUID.randomUUID();
        when(userService.requireActiveDonorLocation(donorId)).thenReturn(position);
        when(matching.findRecipients(position, 5))
                .thenReturn(List.of(new Recipient(near, 800), new Recipient(far, 3300))); // rayon par défaut : 5 km

        var res = service.create(donorId, request(null));

        assertThat(res.status()).isEqualTo("AVAILABLE");
        assertThat(res.type()).isEqualTo("AUTRE");
        assertThat(res.weightKg()).isEqualByComparingTo("10.0"); // 20 × 0,5 kg
        verify(donations).insert(eq(res.id()), eq(donorId), eq("Couscous"), any(), eq("AUTRE"), eq(20),
                eq(new BigDecimal("10.0")), any(), eq("{GLUTEN}"), any(), eq(31.63), eq(-8.0), any(), eq(5), any());
        var event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_CREATED), eq(res.id()), event.capture());
        assertThat(event.getValue()).isInstanceOfSatisfying(DonationCreated.class,
                e -> {
                    assertThat(e.recipientIds()).containsExactly(near, far); // du plus proche au plus éloigné
                    assertThat(e.recipients()).containsExactly(
                            new RecipientDistance(near, 800), new RecipientDistance(far, 3300)); // « à 800 m »
                });
    }

    @Test
    void create_refused_after_ten_donations_in_the_last_hour() {
        when(userService.requireActiveDonorLocation(donorId)).thenReturn(new GeoPoint(31.63, -8.0));
        when(donations.countByDonorIdAndCreatedAtAfter(eq(donorId), any())).thenReturn(10L);

        assertThatThrownBy(() -> service.create(donorId, request(BigDecimal.ONE)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_RATE_LIMIT));
        verify(donations, never()).insert(any(), any(), any(), any(), any(), anyInt(), any(), any(), any(), any(),
                anyDouble(), anyDouble(), any(), anyInt(), any());
        verify(outbox, never()).publish(any(), any(), any());
    }

    @Test
    void create_refused_for_inactive_donor() {
        when(userService.requireActiveDonorLocation(donorId))
                .thenThrow(new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE));

        assertThatThrownBy(() -> service.create(donorId, request(BigDecimal.ONE)))
                .isInstanceOf(BusinessException.class);
        verify(outbox, never()).publish(any(), any(), any());
    }
}
