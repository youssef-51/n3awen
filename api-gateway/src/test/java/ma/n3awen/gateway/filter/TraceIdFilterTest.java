package ma.n3awen.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TraceIdFilterTest {

    @Test
    void reads_the_trace_id_of_a_well_formed_traceparent() {
        assertThat(TraceIdFilter.traceIdOf("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"))
                .isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
    }

    @Test
    void refuses_anything_else() {
        assertThat(TraceIdFilter.traceIdOf(null)).isNull();
        assertThat(TraceIdFilter.traceIdOf("")).isNull();
        assertThat(TraceIdFilter.traceIdOf("garbage")).isNull();
        assertThat(TraceIdFilter.traceIdOf("00-4BF92F3577B34DA6A3CE929D0E0E4736-00f067aa0ba902b7-01")).isNull();
        assertThat(TraceIdFilter.traceIdOf("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01\nERROR faux"))
                .isNull();
        assertThat(TraceIdFilter.traceIdOf("00-" + "0".repeat(32) + "-00f067aa0ba902b7-01")).isNull();
    }
}
