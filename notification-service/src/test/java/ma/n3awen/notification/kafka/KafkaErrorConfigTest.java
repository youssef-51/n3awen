package ma.n3awen.notification.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;

class KafkaErrorConfigTest {

    @Test
    void three_retries_spaced_2s_6s_18s_then_stop() {
        var retry = new KafkaErrorConfig.RetryProperties(3, Duration.ofSeconds(2), 3.0);

        BackOffExecution execution = KafkaErrorConfig.backOff(retry).start();

        assertThat(execution.nextBackOff()).isEqualTo(2_000);
        assertThat(execution.nextBackOff()).isEqualTo(6_000);
        assertThat(execution.nextBackOff()).isEqualTo(18_000);
        assertThat(execution.nextBackOff()).isEqualTo(BackOffExecution.STOP);
    }

    @Test
    void the_retry_settings_can_be_shortened_for_tests() {
        var retry = new KafkaErrorConfig.RetryProperties(2, Duration.ofMillis(100), 2.0);

        BackOffExecution execution = KafkaErrorConfig.backOff(retry).start();

        assertThat(execution.nextBackOff()).isEqualTo(100);
        assertThat(execution.nextBackOff()).isEqualTo(200);
        assertThat(execution.nextBackOff()).isEqualTo(BackOffExecution.STOP);
    }

    @Test
    void a_failed_event_goes_to_the_dlt_of_its_own_topic_and_the_producer_picks_the_partition() {
        var record = new ConsumerRecord<>("donation.created", 2, 41L, "donation-1", "{}");

        var destination = KafkaErrorConfig.deadLetterDestination(record, new IllegalStateException("boom"));

        assertThat(destination.topic()).isEqualTo("donation.created.DLT");
        assertThat(destination.partition()).isNegative();
    }

    @Test
    void every_consumed_topic_has_a_dead_letter_topic_with_three_partitions() {
        var topics = KafkaErrorConfig.deadLetterTopicDefinitions();

        assertThat(topics).extracting(org.apache.kafka.clients.admin.NewTopic::name).containsExactlyInAnyOrder(
                "donation.created.DLT", "donation.reserved.DLT", "donation.released.DLT",
                "donation.collected.DLT", "donation.expired.DLT", "donation.cancelled.DLT",
                "donation.widened.DLT",
                "association.blocked.DLT", "admin.alert.DLT",
                "reservation.disputed.DLT", "reservation.dispute_resolved.DLT",
                "donation.moderated.DLT", "report.decided.DLT", "badge.earned.DLT");
        assertThat(topics).allSatisfy(topic -> assertThat(topic.numPartitions()).isEqualTo(3));
    }
}
