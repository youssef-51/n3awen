package ma.n3awen.notification.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import ma.n3awen.notification.event.DonationEvents.DonationCreated;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import ma.n3awen.notification.event.DonationEvents.DonationWidened;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test de contrat (N3W-43) : les exemples JSON de docs/events/examples/ (la référence, partagée avec core-service)
 * doivent se lire avec les classes de ce service, et ces classes doivent connaître chaque champ du contrat.
 * Jackson 3 (Spring Boot 4) : package tools.jackson, java.time pris en charge nativement.
 */
class EventContractTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    private static Map<String, Class<?>> consumerClasses() {
        Map<String, Class<?>> classes = new LinkedHashMap<>();
        classes.put(Topics.DONATION_CREATED, DonationCreated.class);
        classes.put(Topics.DONATION_WIDENED, DonationWidened.class);
        classes.put(Topics.DONATION_RESERVED, DonationReserved.class);
        classes.put(Topics.DONATION_RELEASED, DonationEvents.DonationReleased.class);
        classes.put(Topics.DONATION_COLLECTED, DonationEvents.DonationCollected.class);
        classes.put(Topics.DONATION_EXPIRED, DonationEvents.DonationExpired.class);
        classes.put(Topics.DONATION_CANCELLED, DonationEvents.DonationCancelled.class);
        classes.put(Topics.ASSOCIATION_VERIFIED, AssociationEvents.AssociationVerified.class);
        classes.put(Topics.ASSOCIATION_BLOCKED, AssociationEvents.AssociationBlocked.class);
        classes.put(Topics.ADMIN_ALERT, AdminEvents.AdminAlert.class);
        classes.put(Topics.RESERVATION_DISPUTED, ReservationEvents.ReservationDisputed.class);
        classes.put(Topics.RESERVATION_DISPUTE_RESOLVED, ReservationEvents.DisputeResolved.class);
        classes.put(Topics.DONATION_MODERATED, ModerationEvents.DonationModerated.class);
        classes.put(Topics.REPORT_DECIDED, ModerationEvents.ReportDecided.class);
        classes.put(Topics.BADGE_EARNED, GamificationEvents.BadgeEarned.class);
        return classes;
    }

    @Test
    void chaque_topic_a_un_exemple_dans_docs_events_et_une_classe_dans_ce_service() throws Exception {
        TreeSet<String> topics = new TreeSet<>();
        for (Field field : Topics.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                topics.add((String) field.get(null));
            }
        }

        assertThat(EventExamples.topics()).as("exemples de docs/events/examples").isEqualTo(topics);
        assertThat(new TreeSet<>(consumerClasses().keySet())).as("classes de ce service").isEqualTo(topics);
    }

    @Test
    void chaque_exemple_est_lisible_et_les_classes_de_ce_service_connaissent_tous_ses_champs() throws Exception {
        List<String> differences = new ArrayList<>();
        for (Map.Entry<String, Class<?>> entry : consumerClasses().entrySet()) {
            String topic = entry.getKey();
            JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, entry.getValue());
            JsonNode example = EventExamples.read(topic);

            EventEnvelope<?> event;
            try (InputStream json = EventExamples.stream(topic)) {
                event = mapper.readValue(json, type);
            }

            assertThat(event.type()).as(topic).isEqualTo(topic);
            assertThat(event.version()).as(topic).isEqualTo(1);
            assertThat(event.eventId()).as(topic).isNotNull();
            assertThat(event.occurredAt()).as(topic).isNotNull();
            // relu puis réécrit : un champ du contrat que la classe ignore disparaîtrait ici et serait signalé
            JsonNode reread = mapper.valueToTree(event.data());
            EventExamples.shapeDifferences(topic + ".data", example.get("data"), reread).forEach(differences::add);
        }

        assertThat(differences).isEmpty();
    }

    @Test
    void donationReservedV1_est_lisible() throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationReserved.class);
        try (InputStream json = EventExamples.stream("donation.reserved")) {
            EventEnvelope<DonationReserved> event = mapper.readValue(json, type);

            assertThat(event.type()).isEqualTo(Topics.DONATION_RESERVED);
            assertThat(event.version()).isEqualTo(1);
            assertThat(event.data().donationId()).isEqualTo(UUID.fromString("00000000-0000-0000-0000-000000001001"));
            assertThat(event.data().expiresAt()).isNotNull();
        }
    }

    @Test
    void donationWidenedV1_est_lisible_avec_les_associations_a_prevenir() throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationWidened.class);
        try (InputStream json = EventExamples.stream("donation.widened")) {
            EventEnvelope<DonationWidened> event = mapper.readValue(json, type);

            assertThat(event.type()).isEqualTo(Topics.DONATION_WIDENED);
            assertThat(event.version()).isEqualTo(1);
            assertThat(event.data().radiusKm()).isEqualTo(10);
            assertThat(event.data().recipientIds()).hasSize(2);
            assertThat(event.data().recipients()).extracting(DonationEvents.RecipientDistance::distanceM)
                    .containsExactly(6200, 9100);
            assertThat(event.data().title()).isEqualTo("Couscous du restaurant");
        }
    }

    @Test
    void donationWidened_d_un_ancien_core_service_sans_titre_ni_distances_reste_lisible() throws Exception {
        String legacy = """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a24","type":"donation.widened","version":1,
                 "occurredAt":"2026-12-14T10:25:30Z","traceId":null,
                 "data":{"donationId":"00000000-0000-0000-0000-000000001001","radiusKm":10,
                         "recipientIds":["00000000-0000-0000-0000-000000000203"]}}
                """;
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationWidened.class);

        EventEnvelope<DonationWidened> event = mapper.readValue(legacy, type);

        assertThat(event.data().recipients()).isNull();
        assertThat(event.data().title()).isNull();
        assertThat(event.data().recipientIds()).hasSize(1);
    }

    @Test
    void donationCreatedV1_est_lisible_avec_les_distances_des_destinataires() throws Exception {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, DonationCreated.class);
        try (InputStream json = EventExamples.stream("donation.created")) {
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

    @Test
    void un_champ_inconnu_est_accepte_meme_avec_un_lecteur_strict() throws Exception {
        var strict = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        String withNewFields = """
                {"eventId":"3e9a5d70-61c4-4b8e-9f1a-5c2d7e8b0a22","type":"donation.created","version":1,
                 "occurredAt":"2026-12-14T10:15:30Z","traceId":null,"champDuFutur":{"a":1},
                 "data":{"donationId":"00000000-0000-0000-0000-000000001001",
                         "donorId":"00000000-0000-0000-0000-000000000102","title":"Pain","type":"PAIN",
                         "weightKg":5,"expireAt":"2026-12-14T13:15:30Z","lat":31.6,"lng":-7.9,
                         "recipientIds":[],"recipients":[{"associationId":"00000000-0000-0000-0000-000000000201",
                         "distanceM":100,"nouveau":true}],"autreChamp":"x"}}
                """;
        JavaType type = strict.getTypeFactory().constructParametricType(EventEnvelope.class, DonationCreated.class);

        EventEnvelope<DonationCreated> event = strict.readValue(withNewFields, type);

        assertThat(event.data().title()).isEqualTo("Pain");
        assertThat(event.data().recipients()).hasSize(1);
    }

    @Test
    void aucun_evenement_ne_contient_de_telephone_ni_d_email() throws Exception {
        for (String topic : EventExamples.topics()) {
            try (InputStream json = EventExamples.stream(topic)) {
                assertThat(allFieldNames(mapper.readTree(json)))
                        .as(topic)
                        .noneMatch(name -> name.matches("(?i).*(phone|telephone|tel|mail).*"));
            }
        }
    }

    private static java.util.List<String> allFieldNames(tools.jackson.databind.JsonNode node) {
        var names = new java.util.ArrayList<String>();
        node.properties().forEach(entry -> {
            names.add(entry.getKey());
            names.addAll(allFieldNames(entry.getValue()));
        });
        node.forEach(child -> names.addAll(allFieldNames(child)));
        return names;
    }
}
