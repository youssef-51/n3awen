package ma.n3awen.notification.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.UUID;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test de contrat : les exemples JSON de docs/events/ (copiés dans src/test/resources/events/)
 * doivent se lire avec les classes de ce service. Ajouter un fichier par événement consommé.
 * Jackson 3 (Spring Boot 4) : package tools.jackson, java.time pris en charge nativement.
 */
class EventContractTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    @Test
    void donationReservedV1_est_lisible() throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationReserved.class);
        try (InputStream json = getClass().getResourceAsStream("/events/donation.reserved.v1.json")) {
            EventEnvelope<DonationReserved> event = mapper.readValue(json, type);

            assertThat(event.type()).isEqualTo(Topics.DONATION_RESERVED);
            assertThat(event.version()).isEqualTo(1);
            assertThat(event.data().donationId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000001001"));
            assertThat(event.data().expiresAt()).isNotNull();
        }
    }
}
