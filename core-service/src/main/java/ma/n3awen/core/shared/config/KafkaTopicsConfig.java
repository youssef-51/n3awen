package ma.n3awen.core.shared.config;

import java.util.List;
import ma.n3awen.core.shared.event.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * Crée les topics au démarrage s'ils n'existent pas : 3 partitions chacun (CDC 13.2).
 * Si Kafka est indisponible au démarrage, l'application démarre quand même (l'outbox garde les événements).
 */
@Configuration
public class KafkaTopicsConfig {

    static final int PARTITIONS = 3;

    @Bean
    KafkaAdmin.NewTopics n3awenTopics() {
        return new KafkaAdmin.NewTopics(topicDefinitions().toArray(NewTopic[]::new));
    }

    /** Les topics du contrat docs/events (un par type d'événement). */
    static List<NewTopic> topicDefinitions() {
        return List.of(
                topic(Topics.DONATION_CREATED),
                topic(Topics.DONATION_RESERVED),
                topic(Topics.DONATION_RELEASED),
                topic(Topics.DONATION_COLLECTED),
                topic(Topics.DONATION_EXPIRED),
                topic(Topics.DONATION_CANCELLED),
                topic(Topics.DONATION_WIDENED),
                topic(Topics.ASSOCIATION_VERIFIED),
                topic(Topics.ASSOCIATION_BLOCKED),
                topic(Topics.ADMIN_ALERT),
                topic(Topics.RESERVATION_DISPUTED),
                topic(Topics.RESERVATION_DISPUTE_RESOLVED),
                topic(Topics.DONATION_MODERATED),
                topic(Topics.REPORT_DECIDED),
                topic(Topics.BADGE_EARNED));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).replicas(1).build();
    }
}
