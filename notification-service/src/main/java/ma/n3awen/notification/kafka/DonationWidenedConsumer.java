package ma.n3awen.notification.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.event.DonationEvents.DonationWidened;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.service.DonationNotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/** Lit donation.widened (contrat : docs/events/) : le rayon d'un don non réservé vient de passer à 10 km (US-24). */
@Component
@RequiredArgsConstructor
@Slf4j
public class DonationWidenedConsumer {

    static final int SUPPORTED_VERSION = 1;

    private final JsonMapper mapper;
    private final DonationNotificationService service;

    @KafkaListener(topics = Topics.DONATION_WIDENED)
    public void onMessage(String payload) throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationWidened.class);
        EventEnvelope<DonationWidened> event = mapper.readValue(payload, type);
        if (event.version() != SUPPORTED_VERSION) {
            log.warn("donation.widened en version {} non gérée, ignoré (eventId={})", event.version(), event.eventId());
            return;
        }
        service.onDonationWidened(event);
    }
}
