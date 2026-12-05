package ma.n3awen.notification.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

/**
 * Erreurs de traitement des événements. Par défaut Spring Kafka réessaie 9 fois sans attendre puis abandonne
 * le message : une base de données indisponible 2 secondes ferait perdre des notifications. Ici : jusqu'à 2 minutes
 * d'essais espacés (1 s, 2 s, 4 s... 30 s). Un message illisible (JSON invalide) n'est jamais réessayé.
 * Après abandon l'erreur est journalisée ; une file d'erreurs (dead-letter) pourra être ajoutée plus tard.
 */
@Configuration
@Slf4j
public class KafkaErrorConfig {

    static final long MAX_ELAPSED_MS = 120_000;

    @Bean
    DefaultErrorHandler kafkaErrorHandler() {
        var backOff = new ExponentialBackOff(1_000, 2.0);
        backOff.setMaxInterval(30_000);
        backOff.setMaxElapsedTime(MAX_ELAPSED_MS);
        var handler = new DefaultErrorHandler((record, exception) ->
                log.error("Événement abandonné : topic={} partition={} offset={}",
                        record.topic(), record.partition(), record.offset(), exception), backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }
}
