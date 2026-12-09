package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.repository.DonationWideningRepository;
import ma.n3awen.core.donation.repository.DonationWideningRepository.Widened;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationWidened;
import ma.n3awen.core.shared.event.DonationEvents.RecipientDistance;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.GeoPoint;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** US-24 : élargissement du rayon à 10 km après 10 minutes, avec une horloge qu'on avance à la main. */
class DonationWideningServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");

    private final DonationWideningRepository repository = mock(DonationWideningRepository.class);
    private final MatchingService matching = mock(MatchingService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final N3awenProperties props = new N3awenProperties("http://localhost", null, null,
            new N3awenProperties.Matching(5, 10, Duration.ofMinutes(10)), null, null, null);
    private final MutableClock clock = new MutableClock(T0);
    private final DonationWideningService service =
            new DonationWideningService(repository, matching, outbox, props, clock);

    private final UUID donationId = UUID.randomUUID();
    private final UUID near = UUID.randomUUID();
    private final UUID onTheEdge = UUID.randomUUID();
    private final UUID farther = UUID.randomUUID();
    private final UUID farthest = UUID.randomUUID();

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceMinutes(long minutes) {
            now = now.plusSeconds(minutes * 60);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private Widened widened(int previousRadiusKm) {
        return new Widened(donationId, "Couscous", "PLAT", new BigDecimal("10.0"), T0.plusSeconds(7200),
                31.6258, -7.9891, previousRadiusKm);
    }

    @Test
    void only_donations_published_at_least_ten_minutes_ago_are_asked_for() {
        service.widenUnreservedDonations();
        verify(repository).widenDue(T0, T0.minus(Duration.ofMinutes(10)), 10, DonationWideningService.BATCH_SIZE);

        clock.advanceMinutes(7);
        service.widenUnreservedDonations();
        verify(repository).widenDue(T0.plusSeconds(7 * 60), T0.minus(Duration.ofMinutes(3)), 10,
                DonationWideningService.BATCH_SIZE);
    }

    @Test
    void nothing_is_published_when_no_donation_is_due() {
        when(repository.widenDue(any(), any(), anyInt(), anyInt())).thenReturn(List.of());

        assertThat(service.widenUnreservedDonations()).isZero();

        verify(outbox, never()).publish(any(), any(), any());
        verify(matching, never()).findRecipients(any(), anyInt());
    }

    @Test
    void associations_already_notified_inside_the_old_radius_are_not_notified_again() {
        when(repository.widenDue(any(), any(), anyInt(), anyInt())).thenReturn(List.of(widened(5)));
        when(matching.findRecipients(new GeoPoint(31.6258, -7.9891), 10)).thenReturn(List.of(
                new Recipient(near, 800),
                new Recipient(onTheEdge, 5000),
                new Recipient(farther, 5001),
                new Recipient(farthest, 9400)));

        int count = service.widenUnreservedDonations();

        assertThat(count).isEqualTo(1);
        var data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_WIDENED), eq(donationId), data.capture());
        var event = (DonationWidened) data.getValue();
        assertThat(event.donationId()).isEqualTo(donationId);
        assertThat(event.radiusKm()).isEqualTo(10);
        assertThat(event.recipientIds()).containsExactly(farther, farthest);
        assertThat(event.recipients()).containsExactly(new RecipientDistance(farther, 5001),
                new RecipientDistance(farthest, 9400));
        assertThat(event.title()).isEqualTo("Couscous");
        assertThat(event.type()).isEqualTo("PLAT");
        assertThat(event.weightKg()).isEqualByComparingTo("10.0");
        assertThat(event.expireAt()).isEqualTo(T0.plusSeconds(7200));
        assertThat(event.lat()).isEqualTo(31.6258);
        assertThat(event.lng()).isEqualTo(-7.9891);
    }

    @Test
    void the_old_radius_of_each_donation_decides_who_is_new() {
        when(repository.widenDue(any(), any(), anyInt(), anyInt())).thenReturn(List.of(widened(7)));
        when(matching.findRecipients(any(), eq(10))).thenReturn(List.of(
                new Recipient(near, 5001), new Recipient(farther, 7001)));

        service.widenUnreservedDonations();

        var data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_WIDENED), eq(donationId), data.capture());
        assertThat(((DonationWidened) data.getValue()).recipientIds()).containsExactly(farther);
    }

    @Test
    void the_radius_is_widened_even_when_no_new_association_is_in_range() {
        when(repository.widenDue(any(), any(), anyInt(), anyInt())).thenReturn(List.of(widened(5)));
        when(matching.findRecipients(any(), eq(10))).thenReturn(List.of(new Recipient(near, 800)));

        service.widenUnreservedDonations();

        var data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_WIDENED), eq(donationId), data.capture());
        assertThat(((DonationWidened) data.getValue()).recipientIds()).isEmpty();
    }
}
