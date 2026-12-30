package ma.n3awen.notification.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class TraceIdRecordInterceptorTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    private final TraceIdRecordInterceptor interceptor = new TraceIdRecordInterceptor();

    @AfterEach
    void clean() {
        MDC.clear();
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("donation.created", 0, 0L, "key", value);
    }

    @Test
    void the_trace_id_of_the_envelope_is_in_the_logs_while_the_event_is_processed() {
        var record = record("{\"eventId\":\"e1\",\"type\":\"donation.created\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-14T10:15:30Z\",\"traceId\":\"" + TRACE + "\",\"data\":{}}");

        var returned = interceptor.intercept(record, null);

        assertThat(returned).isSameAs(record);
        assertThat(MDC.get("traceId")).isEqualTo(TRACE);
    }

    @Test
    void the_trace_id_is_removed_once_the_event_is_processed() {
        interceptor.intercept(record("{\"traceId\":\"" + TRACE + "\"}"), null);

        interceptor.afterRecord(record("{}"), null);

        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void an_event_without_trace_id_leaves_the_logs_untouched() {
        interceptor.intercept(record("{\"traceId\":null,\"data\":{}}"), null);
        interceptor.intercept(record(null), null);
        interceptor.intercept(record("pas du json"), null);

        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void a_trace_id_that_is_not_hexadecimal_never_reaches_the_logs() {
        interceptor.intercept(record("{\"traceId\":\"x\\n2026 ERROR faux log\"}"), null);

        assertThat(MDC.get("traceId")).isNull();
    }
}
