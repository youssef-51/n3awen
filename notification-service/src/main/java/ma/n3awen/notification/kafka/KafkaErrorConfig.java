package ma.n3awen.notification.kafka;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.event.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.BackOff;
import tools.jackson.core.JacksonException;

/**
 * Erreurs de traitement des événements (CDC 13.2, ADR-003) : 3 nouvelles tentatives espacées, puis le message part
 * dans le topic de rejet du topic d'origine (donation.created -> donation.created.DLT) et la lecture continue.
 *
 * <p>Par défaut Spring Kafka réessaie 9 fois sans attendre puis abandonne le message : une base de données
 * indisponible 2 secondes ferait perdre des notifications. Ici les essais sont espacés (2 s, 6 s, 18 s). Un message
 * illisible (JSON invalide) n'est jamais réessayé : il va directement dans le topic de rejet. Rien n'est perdu :
 * le message d'origine, sa clé et la raison de l'échec (en-têtes kafka_dlt-*) restent dans le topic de rejet, d'où
 * on peut le rejouer une fois la cause corrigée. Si l'envoi dans le topic de rejet échoue, le message est relu
 * et retraité : il n'est abandonné qu'une fois sauvegardé.
 */
@Configuration
@EnableConfigurationProperties(KafkaErrorConfig.RetryProperties.class)
@Slf4j
public class KafkaErrorConfig {

    static final String DLT_SUFFIX = ".DLT";
    static final int PARTITIONS = 3;
    /** Topics lus par ce service : chacun a son topic de rejet. */
    static final List<String> CONSUMED_TOPICS = List.of(
            Topics.DONATION_CREATED, Topics.DONATION_RESERVED, Topics.DONATION_RELEASED,
            Topics.DONATION_COLLECTED, Topics.DONATION_EXPIRED, Topics.DONATION_CANCELLED,
            Topics.DONATION_WIDENED,
            Topics.ASSOCIATION_BLOCKED, Topics.ADMIN_ALERT,
            Topics.RESERVATION_DISPUTED, Topics.RESERVATION_DISPUTE_RESOLVED,
            Topics.DONATION_MODERATED, Topics.REPORT_DECIDED, Topics.BADGE_EARNED);

    /** n3awen.kafka.retry.* : les valeurs par défaut sont celles du CDC ; les tests raccourcissent les délais. */
    @ConfigurationProperties("n3awen.kafka.retry")
    public record RetryProperties(
            @DefaultValue("3") int maxRetries,
            @DefaultValue("2s") Duration initialInterval,
            @DefaultValue("3.0") double multiplier) {
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaOperations<String, String> kafka, MeterRegistry meters,
                                          RetryProperties retry) {
        var publisher = new DeadLetterPublishingRecoverer(kafka, KafkaErrorConfig::deadLetterDestination);
        var handler = new DefaultErrorHandler((record, exception) -> {
            publisher.accept(record, exception);   // si l'envoi échoue, le message est retraité
            meters.counter("notification.events.dead_lettered", "topic", record.topic()).increment();
            log.error("Événement envoyé dans {} : partition={} offset={} clé={}",
                    record.topic() + DLT_SUFFIX, record.partition(), record.offset(), record.key(), exception);
        }, backOff(retry));
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }

    /** Topics de rejet des topics consommés : même nombre de partitions (3), créés au démarrage s'ils manquent. */
    @Bean
    KafkaAdmin.NewTopics deadLetterTopics() {
        return new KafkaAdmin.NewTopics(deadLetterTopicDefinitions().toArray(NewTopic[]::new));
    }

    /** Un consommateur de plus ajoute son topic à CONSUMED_TOPICS. */
    static List<NewTopic> deadLetterTopicDefinitions() {
        return CONSUMED_TOPICS.stream()
                .map(topic -> TopicBuilder.name(topic + DLT_SUFFIX).partitions(PARTITIONS).replicas(1).build())
                .toList();
    }

    static BackOff backOff(RetryProperties retry) {
        var backOff = new ExponentialBackOffWithMaxRetries(retry.maxRetries());
        backOff.setInitialInterval(retry.initialInterval().toMillis());
        backOff.setMultiplier(retry.multiplier());
        return backOff;
    }

    /** Topic de rejet = topic d'origine + « .DLT ». Partition -1 : Kafka choisit selon la clé (donationId). */
    static TopicPartition deadLetterDestination(ConsumerRecord<?, ?> record, Exception exception) {
        return new TopicPartition(record.topic() + DLT_SUFFIX, -1);
    }
}
