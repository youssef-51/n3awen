package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.repository.DonationExpirationRepository;
import ma.n3awen.core.donation.repository.DonationExpirationRepository.Expired;
import ma.n3awen.core.shared.event.DonationEvents.DonationExpired;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonationExpirationServiceTest {

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    private final DonationExpirationRepository repository = mock(DonationExpirationRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final MutableClock clock = new MutableClock(T0);
    private final DonationExpirationService service = new DonationExpirationService(repository, outbox, clock);

    /** Horloge qu'on avance à la main : le test n'attend jamais pour de vrai. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void publishes_donation_expired_through_the_outbox_for_each_expired_donation() {
        var first = new Expired(UUID.randomUUID(), UUID.randomUUID());
        var second = new Expired(UUID.randomUUID(), UUID.randomUUID());
        when(repository.expireOverdue(T0, DonationExpirationService.BATCH_SIZE)).thenReturn(List.of(first, second));

        int count = service.expireOverdueDonations();

        assertThat(count).isEqualTo(2);
        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq(Topics.DONATION_EXPIRED), eq(first.donationId()), data.capture());
        assertThat(data.getValue()).isEqualTo(new DonationExpired(first.donationId(), first.donorId()));
        verify(outbox).publish(eq(Topics.DONATION_EXPIRED), eq(second.donationId()), any(DonationExpired.class));
    }

    @Test
    void does_nothing_when_no_donation_is_overdue() {
        when(repository.expireOverdue(any(), any(Integer.class))).thenReturn(List.of());

        assertThat(service.expireOverdueDonations()).isZero();

        verify(outbox, never()).publish(any(), any(), any());
    }

    @Test
    void uses_the_injected_clock_so_time_can_be_advanced_without_waiting() {
        when(repository.expireOverdue(any(), any(Integer.class))).thenReturn(List.of());

        service.expireOverdueDonations();
        clock.advanceSeconds(61);
        service.expireOverdueDonations();

        verify(repository).expireOverdue(T0, DonationExpirationService.BATCH_SIZE);
        verify(repository).expireOverdue(T0.plusSeconds(61), DonationExpirationService.BATCH_SIZE);
    }
}
