package ma.n3awen.notification.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.event.DonationEvents.DonationCreated;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.repository.DonationInfoStore;
import ma.n3awen.notification.service.DonationNotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/** Lit donation.created (contrat : docs/events/) et le confie au service de notification. */
@Component
@RequiredArgsConstructor
@Slf4j
public class DonationCreatedConsumer {

    static final int SUPPORTED_VERSION = 1;

    private final JsonMapper mapper;
    private final DonationNotificationService service;
    private final DonationInfoStore donationInfo;

    @KafkaListener(topics = Topics.DONATION_CREATED)
    public void onMessage(String payload) throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationCreated.class);
        EventEnvelope<DonationCreated> event = mapper.readValue(payload, type);
        if (event.version() != SUPPORTED_VERSION) {
            log.warn("donation.created en version {} non gérée, ignoré (eventId={})", event.version(), event.eventId());
            return;
        }
        // Le titre sert aux notifications de cycle de vie (réservé, collecté...). Sans risque si l'événement est
        // rejoué : l'enregistrement est ignoré quand le don est déjà connu.
        donationInfo.save(event.data().donationId(), event.data().title());
        service.onDonationCreated(event);
    }
}
