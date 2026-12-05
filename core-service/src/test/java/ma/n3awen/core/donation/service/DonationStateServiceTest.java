package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationCollection;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class DonationStateServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final DonationStateRepository repository = mock(DonationStateRepository.class);
    private final DonationStateService service = new DonationStateService(repository);
    private final UUID donationId = UUID.randomUUID();

    @Test
    void reserving_an_available_donation_returns_the_donor_id() {
        UUID donorId = UUID.randomUUID();
        when(repository.markReserved(donationId, NOW)).thenReturn(Optional.of(donorId));

        assertThat(service.reserve(donationId, NOW)).isEqualTo(donorId);
    }

    @Test
    void an_existing_donation_that_cannot_be_reserved_gives_409() {
        when(repository.markReserved(donationId, NOW)).thenReturn(Optional.empty());
        when(repository.exists(donationId)).thenReturn(true);

        assertThatThrownBy(() -> service.reserve(donationId, NOW))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_AVAILABLE));
    }

    @Test
    void an_unknown_donation_gives_404() {
        when(repository.markReserved(donationId, NOW)).thenReturn(Optional.empty());
        when(repository.exists(donationId)).thenReturn(false);

        assertThatThrownBy(() -> service.reserve(donationId, NOW))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
    }

    @Test
    void releasing_a_reserved_donation_makes_it_available_again_and_returns_the_donor() {
        UUID donorId = UUID.randomUUID();
        when(repository.markAvailable(donationId, NOW)).thenReturn(Optional.of(donorId));

        assertThat(service.release(donationId, NOW)).contains(donorId);
    }

    @Test
    void releasing_a_donation_whose_status_already_changed_does_nothing() {
        when(repository.markAvailable(donationId, NOW)).thenReturn(Optional.empty());

        assertThat(service.release(donationId, NOW)).isEmpty();
    }

    @Test
    void collecting_a_reserved_donation_returns_the_donor_and_the_weight() {
        var collection = new DonationCollection(UUID.randomUUID(), new BigDecimal("12.50"));
        when(repository.markCollected(donationId, NOW)).thenReturn(Optional.of(collection));

        assertThat(service.collect(donationId, NOW)).contains(collection);
    }

    @Test
    void collecting_a_donation_that_is_no_longer_reserved_does_nothing() {
        when(repository.markCollected(donationId, NOW)).thenReturn(Optional.empty());

        assertThat(service.collect(donationId, NOW)).isEmpty();
    }
}
