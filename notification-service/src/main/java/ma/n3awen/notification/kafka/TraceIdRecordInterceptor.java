package ma.n3awen.notification.kafka;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.stereotype.Component;

/**
 * Remet le traceId de la requête d'origine dans les logs pendant le traitement d'un événement Kafka (N3W-46).
 *
 * <p>core-service écrit le traceId de la requête HTTP dans l'enveloppe de l'événement (champ traceId). Entre
 * l'écriture dans l'outbox et la publication sur Kafka, le contexte de trace est perdu (le relais tourne dans
 * un autre thread) : c'est donc le champ de l'enveloppe, et non un en-tête Kafka, qui fait le lien. Avec le
 * traceId de la requête, un seul filtre sur les logs des deux services suit un don de bout en bout.
 */
@Component
public class TraceIdRecordInterceptor implements RecordInterceptor<String, String> {

    static final String MDC_KEY = "traceId";
    /** 16 ou 32 caractères hexadécimaux : le format des traceId Micrometer. Rien d'autre n'entre dans les logs. */
    private static final Pattern TRACE_ID = Pattern.compile("\"traceId\"\\s*:\\s*\"([0-9a-fA-F]{16,32})\"");

    @Override
    public ConsumerRecord<String, String> intercept(ConsumerRecord<String, String> record,
                                                    Consumer<String, String> consumer) {
        String traceId = extractTraceId(record.value());
        if (traceId != null) {
            MDC.put(MDC_KEY, traceId);
        }
        return record;
    }

    @Override
    public void afterRecord(ConsumerRecord<String, String> record, Consumer<String, String> consumer) {
        MDC.remove(MDC_KEY);
    }

    static String extractTraceId(String payload) {
        if (payload == null) {
            return null;
        }
        Matcher matcher = TRACE_ID.matcher(payload);
        return matcher.find() ? matcher.group(1) : null;
    }
}
