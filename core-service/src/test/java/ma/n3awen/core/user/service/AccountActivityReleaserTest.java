package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AccountCleanupRepository;
import ma.n3awen.core.user.repository.AccountCleanupRepository.CancelledDonation;
import ma.n3awen.core.user.repository.AccountCleanupRepository.CancelledReservation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AccountActivityReleaserTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final AccountCleanupRepository cleanup = mock(AccountCleanupRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final AccountActivityReleaser releaser = new AccountActivityReleaser(cleanup, outbox);

    private final UUID userId = UUID.randomUUID();

    private User account(UserType type) {
        return new User(userId, type, AccountStatus.ACTIVE, "Compte", "c@test.ma", true, "hash", "fr");
    }

    @Test
    void a_donors_cancelled_donations_are_announced_with_the_reservation_holder() {
        UUID donation = UUID.randomUUID();
        UUID association = UUID.randomUUID();
        when(cleanup.cancelDonorDonations(userId, NOW))
                .thenReturn(List.of(new CancelledDonation(donation, userId, association, UUID.randomUUID())));

        releaser.release(account(UserType.DONOR), NOW);

        var event = ArgumentCaptor.forClass(DonationCancelled.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donation), event.capture());
        assertThat(event.getValue().cancelledBy()).isEqualTo("DONOR");
        assertThat(event.getValue().associationId()).isEqualTo(association);
        assertThat(event.getValue().reservationId()).isNull(); // c'est le don qui est annulé, pas seulement la réservation
    }

    @Test
    void an_associations_cancelled_reservations_are_announced_so_donations_come_back_on_the_map() {
        UUID donation = UUID.randomUUID();
        UUID donor = UUID.randomUUID();
        UUID reservation = UUID.randomUUID();
        when(cleanup.cancelAssociationReservations(userId, NOW))
                .thenReturn(List.of(new CancelledReservation(reservation, donation, donor)));

        releaser.release(account(UserType.ASSOCIATION), NOW);

        var event = ArgumentCaptor.forClass(DonationCancelled.class);
        verify(outbox).publish(eq(Topics.DONATION_CANCELLED), eq(donation), event.capture());
        assertThat(event.getValue().cancelledBy()).isEqualTo("ASSOCIATION");
        assertThat(event.getValue().donorId()).isEqualTo(donor);
        assertThat(event.getValue().associationId()).isEqualTo(userId);
        assertThat(event.getValue().reservationId()).isEqualTo(reservation);
    }

    @Test
    void nothing_to_release_publishes_nothing() {
        releaser.release(account(UserType.DONOR), NOW);
        releaser.release(account(UserType.ASSOCIATION), NOW);

        org.mockito.Mockito.verifyNoInteractions(outbox);
    }
}
