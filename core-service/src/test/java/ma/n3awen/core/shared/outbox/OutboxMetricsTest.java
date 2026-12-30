package ma.n3awen.core.shared.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class OutboxMetricsTest {

    private final OutboxRepository outbox = mock(OutboxRepository.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @Test
    void the_gauge_follows_the_number_of_unpublished_events() {
        when(outbox.countUnpublished()).thenReturn(0L, 7L);
        new OutboxMetrics(outbox, meters);

        var gauge = meters.get("n3awen.outbox.pending").gauge();

        assertThat(gauge.value()).isEqualTo(0.0);
        assertThat(gauge.value()).isEqualTo(7.0);
    }

    @Test
    void a_database_error_gives_nan_instead_of_breaking_the_scrape() {
        when(outbox.countUnpublished()).thenThrow(new IllegalStateException("base arrêtée"));
        new OutboxMetrics(outbox, meters);

        assertThat(meters.get("n3awen.outbox.pending").gauge().value()).isNaN();
    }
}
