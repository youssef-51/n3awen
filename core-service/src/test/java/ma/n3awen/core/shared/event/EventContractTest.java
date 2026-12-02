package ma.n3awen.core.shared.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ma.n3awen.core.shared.event.DonationEvents.DonationReserved;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test de contrat côté producteur : le JSON produit doit garder les noms de champs
 * décrits dans docs/events/. Si ce test casse, la modification n'est pas compatible.
 * Jackson 3 (Spring Boot 4) : package tools.jackson, java.time pris en charge nativement.
 */
class EventContractTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void donationReservedV1_garde_ses_champs() {
        var data = new DonationReserved(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Instant.now());
        Map<String, Object> json = mapper.convertValue(EventEnvelope.of(Topics.DONATION_RESERVED, data, "trace"), Map.class);

        assertThat(json).containsOnlyKeys("eventId", "type", "version", "occurredAt", "traceId", "data");
        Map<String, Object> payload = (Map<String, Object>) json.get("data");
        assertThat(payload).containsOnlyKeys("donationId", "reservationId", "donorId", "associationId", "expiresAt");
        // les dates doivent sortir en texte ISO 8601 (ex. "2026-12-14T10:30:30Z"), pas en nombre
        assertThat(payload.get("expiresAt")).isInstanceOf(String.class);
    }
}
