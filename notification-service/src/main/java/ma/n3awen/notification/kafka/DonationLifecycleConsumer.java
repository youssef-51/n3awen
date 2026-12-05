package ma.n3awen.notification.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.event.DonationEvents.DonationCancelled;
import ma.n3awen.notification.event.DonationEvents.DonationCollected;
import ma.n3awen.notification.event.DonationEvents.DonationExpired;
import ma.n3awen.notification.event.DonationEvents.DonationReleased;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.service.LifecycleNotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lit les événements de cycle de vie d'un don (contrat : docs/events/) et les confie au service de notification.
 * Les erreurs suivent la politique de KafkaErrorConfig : 3 nouvelles tentatives puis topic .DLT.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DonationLifecycleConsumer {

    static final int SUPPORTED_VERSION = 1;

    private final JsonMapper mapper;
    private final LifecycleNotificationService service;

    @KafkaListener(topics = Topics.DONATION_RESERVED)
    public void onReserved(String payload) {
        EventEnvelope<DonationReserved> event = read(payload, DonationReserved.class);
        if (supported(event)) {
            service.onReserved(event);
        }
    }

    @KafkaListener(topics = Topics.DONATION_RELEASED)
    public void onReleased(String payload) {
        EventEnvelope<DonationReleased> event = read(payload, DonationReleased.class);
        if (supported(event)) {
            service.onReleased(event);
        }
    }

    @KafkaListener(topics = Topics.DONATION_COLLECTED)
    public void onCollected(String payload) {
        EventEnvelope<DonationCollected> event = read(payload, DonationCollected.class);
        if (supported(event)) {
            service.onCollected(event);
        }
    }

    @KafkaListener(topics = Topics.DONATION_EXPIRED)
    public void onExpired(String payload) {
        EventEnvelope<DonationExpired> event = read(payload, DonationExpired.class);
        if (supported(event)) {
            service.onExpired(event);
        }
    }

    @KafkaListener(topics = Topics.DONATION_CANCELLED)
    public void onCancelled(String payload) {
        EventEnvelope<DonationCancelled> event = read(payload, DonationCancelled.class);
        if (supported(event)) {
            service.onCancelled(event);
        }
    }

    private <T> EventEnvelope<T> read(String payload, Class<T> dataType) {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, dataType);
        return mapper.readValue(payload, type);
    }

    private static boolean supported(EventEnvelope<?> event) {
        if (event.version() != SUPPORTED_VERSION) {
            log.warn("{} en version {} non gérée, ignoré (eventId={})", event.type(), event.version(), event.eventId());
            return false;
        }
        return true;
    }
}
