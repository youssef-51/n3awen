package ma.n3awen.core.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import ma.n3awen.core.shared.event.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;

/** Contrat Kafka (N3W-43, CDC 13.2) : tous les topics existent, avec 3 partitions chacun. */
class KafkaTopicsConfigTest {

    @Test
    void every_topic_is_created_with_three_partitions() throws Exception {
        List<String> expected = new ArrayList<>();
        for (Field field : Topics.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                expected.add((String) field.get(null));
            }
        }

        var topics = KafkaTopicsConfig.topicDefinitions();

        assertThat(topics).extracting(NewTopic::name).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(topics).extracting(NewTopic::numPartitions).containsOnly(3);
    }
}
