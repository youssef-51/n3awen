package ma.n3awen.notification.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.UUID;
import ma.n3awen.notification.event.DonationEvents.DonationCreated;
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

    @Test
    void donationCreatedV1_est_lisible_avec_les_distances_des_destinataires() throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationCreated.class);
        try (InputStream json = getClass().getResourceAsStream("/events/donation.created.v1.json")) {
            EventEnvelope<DonationCreated> event = mapper.readValue(json, type);

            assertThat(event.type()).isEqualTo(Topics.DONATION_CREATED);
            assertThat(event.version()).isEqualTo(1);
            assertThat(event.data().title()).isEqualTo("Couscous du restaurant");
            assertThat(event.data().recipientIds()).hasSize(2);
            assertThat(event.data().recipients()).extracting(DonationEvents.RecipientDistance::distanceM)
                    .containsExactly(800, 3300);
        }
    }

    @Test
    void donationCreated_d_un_ancien_core_service_sans_distances_reste_lisible() throws Exception {
        String legacy = """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a22","type":"donation.created","version":1,
                 "occurredAt":"2026-12-14T10:15:30Z","traceId":null,
                 "data":{"donationId":"00000000-0000-0000-0000-000000001001",
                         "donorId":"00000000-0000-0000-0000-000000000102","title":"Pain","type":"PAIN",
                         "weightKg":5,"expireAt":"2026-12-14T13:15:30Z","lat":31.6,"lng":-7.9,
                         "recipientIds":["00000000-0000-0000-0000-000000000201"]}}
                """;
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationCreated.class);

        EventEnvelope<DonationCreated> event = mapper.readValue(legacy, type);

        assertThat(event.data().recipients()).isNull();
        assertThat(event.data().recipientIds()).hasSize(1);
    }
}
