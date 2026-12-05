package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class DonationExpirationJobTest {

    private final DonationExpirationService service = mock(DonationExpirationService.class);
    private final DonationExpirationJob job = new DonationExpirationJob(service);

    @Test
    void run_delegates_to_the_service() {
        job.run();

        verify(service).expireOverdueDonations();
    }

    @Test
    void a_failing_pass_does_not_stop_the_scheduler() {
        when(service.expireOverdueDonations()).thenThrow(new IllegalStateException("base indisponible"));

        assertThatCode(job::run).doesNotThrowAnyException();
    }
}
