package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class ReservationReleaseJobTest {

    private final ReservationReleaseService service = mock(ReservationReleaseService.class);
    private final ReservationReleaseJob job = new ReservationReleaseJob(service);

    @Test
    void run_delegates_to_the_service() {
        job.run();

        verify(service).releaseExpiredReservations();
    }

    @Test
    void a_failing_pass_does_not_stop_the_scheduler() {
        when(service.releaseExpiredReservations()).thenThrow(new IllegalStateException("base indisponible"));

        assertThatCode(job::run).doesNotThrowAnyException();
    }
}
