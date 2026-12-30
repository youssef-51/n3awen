package ma.n3awen.core.shared.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import ma.n3awen.core.shared.event.AdminEvents.AdminAlert;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationVerified;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.DonationEvents.DonationCollected;
import ma.n3awen.core.shared.event.DonationEvents.DonationCreated;
import ma.n3awen.core.shared.event.DonationEvents.DonationExpired;
import ma.n3awen.core.shared.event.DonationEvents.DonationReleased;
import ma.n3awen.core.shared.event.DonationEvents.DonationReserved;
import ma.n3awen.core.shared.event.DonationEvents.DonationWidened;
import ma.n3awen.core.shared.event.DonationEvents.RecipientDistance;
import ma.n3awen.core.shared.event.GamificationEvents.BadgeEarned;
import ma.n3awen.core.shared.event.ModerationEvents.DonationModerated;
import ma.n3awen.core.shared.event.ModerationEvents.ReportDecided;
import ma.n3awen.core.shared.event.ReservationEvents.DisputeResolved;
import ma.n3awen.core.shared.event.ReservationEvents.ReservationDisputed;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test de contrat côté producteur (N3W-43) : pour chacun des 15 événements, le JSON que core-service écrit dans
 * Kafka a exactement les champs et les types de l'exemple docs/events/examples/. Si un de ces tests casse :
 * - champ renommé, supprimé ou type changé : créer une version 2 de l'événement (voir docs/events/README.md) ;
 * - champ ajouté : version inchangée, mais l'exemple et le tableau de docs/events doivent être mis à jour, ainsi
 *   que la copie des classes de notification-service.
 * Jackson 3 (Spring Boot 4) : package tools.jackson, java.time pris en charge nativement.
 */
class EventContractTest {

    private static final UUID DONATION = UUID.fromString("00000000-0000-0000-0000-000000001001");
    private static final UUID DONOR = UUID.fromString("00000000-0000-0000-0000-000000000102");
    private static final UUID ASSOCIATION = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID RESERVATION = UUID.fromString("5d1c2b3a-0000-4000-8000-000000000001");
    private static final Instant NOW = Instant.parse("2026-12-14T10:15:30Z");

    private final JsonMapper mapper = JsonMapper.builder().build();

    /** Un exemplaire de chaque événement, tous champs renseignés. */
    private static Map<String, Object> samples() {
        Map<String, Object> samples = new LinkedHashMap<>();
        List<RecipientDistance> recipients = List.of(new RecipientDistance(ASSOCIATION, 800));
        samples.put(Topics.DONATION_CREATED, new DonationCreated(DONATION, DONOR, "Couscous", "PLAT",
                new BigDecimal("10.0"), NOW, 31.6295, -7.9811, List.of(ASSOCIATION), recipients));
        samples.put(Topics.DONATION_WIDENED, new DonationWidened(DONATION, 10, List.of(ASSOCIATION), "Couscous",
                "PLAT", new BigDecimal("10.0"), NOW, 31.6258, -7.9891, recipients));
        samples.put(Topics.DONATION_RESERVED, new DonationReserved(DONATION, RESERVATION, DONOR, ASSOCIATION, NOW));
        samples.put(Topics.DONATION_RELEASED, new DonationReleased(DONATION, RESERVATION, DONOR, ASSOCIATION, 1));
        samples.put(Topics.DONATION_COLLECTED, new DonationCollected(DONATION, RESERVATION, DONOR, ASSOCIATION,
                new BigDecimal("10.0"), 100, 50));
        samples.put(Topics.DONATION_EXPIRED, new DonationExpired(DONATION, DONOR));
        samples.put(Topics.DONATION_CANCELLED,
                new DonationCancelled(DONATION, DONOR, ASSOCIATION, "ASSOCIATION", RESERVATION));
        samples.put(Topics.ASSOCIATION_VERIFIED, new AssociationVerified(ASSOCIATION, "APPROVED", "Dossier complet"));
        samples.put(Topics.ASSOCIATION_BLOCKED, new AssociationBlocked(ASSOCIATION, NOW, 20));
        samples.put(Topics.ADMIN_ALERT,
                new AdminAlert("REPEATED_BLOCKS", ASSOCIATION, "Association Amal", 3, 90, List.of(DONOR)));
        samples.put(Topics.RESERVATION_DISPUTED,
                new ReservationDisputed(RESERVATION, DONATION, "Couscous", DONOR, ASSOCIATION, "Association Amal"));
        samples.put(Topics.RESERVATION_DISPUTE_RESOLVED,
                new DisputeResolved(RESERVATION, DONATION, "Couscous", DONOR, ASSOCIATION, "ACCEPTED", "DONOR", true));
        samples.put(Topics.DONATION_MODERATED,
                new DonationModerated(DONATION, "Couscous", DONOR, "HIDDEN", "SYSTEM", List.of(DONOR)));
        samples.put(Topics.REPORT_DECIDED, new ReportDecided(RESERVATION, DONATION, "Couscous", ASSOCIATION, "ACCEPTED"));
        samples.put(Topics.BADGE_EARNED, new BadgeEarned(DONOR, "HERO", "Héros anti-gaspi", 100));
        return samples;
    }

    private static TreeSet<String> topicConstants() throws IllegalAccessException {
        TreeSet<String> topics = new TreeSet<>();
        for (Field field : Topics.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                topics.add((String) field.get(null));
            }
        }
        return topics;
    }

    @Test
    void chaque_topic_a_un_exemple_dans_docs_events_et_un_exemplaire_dans_ce_test() throws Exception {
        assertThat(EventExamples.topics()).as("exemples de docs/events/examples").isEqualTo(topicConstants());
        assertThat(new TreeSet<>(samples().keySet())).as("exemplaires de ce test").isEqualTo(topicConstants());
    }

    @Test
    void le_json_de_chaque_evenement_a_les_champs_et_les_types_de_l_exemple() throws Exception {
        List<String> differences = new ArrayList<>();
        for (Map.Entry<String, Object> sample : samples().entrySet()) {
            JsonNode actual = mapper.valueToTree(EventEnvelope.of(sample.getKey(), sample.getValue(), "trace"));
            JsonNode expected = EventExamples.read(sample.getKey());
            EventExamples.shapeDifferences(sample.getKey(), expected, actual).forEach(differences::add);
        }

        assertThat(differences).isEmpty();
    }

    @Test
    void l_enveloppe_est_commune_et_en_version_1() throws Exception {
        for (Map.Entry<String, Object> sample : samples().entrySet()) {
            JsonNode json = mapper.valueToTree(EventEnvelope.of(sample.getKey(), sample.getValue(), "trace"));

            assertThat(json.get("type").asString()).as(sample.getKey()).isEqualTo(sample.getKey());
            assertThat(json.get("version").asInt()).as(sample.getKey()).isEqualTo(1);
            assertThat(UUID.fromString(json.get("eventId").asString())).isNotNull();
            // les dates sortent en texte ISO 8601 (ex. "2026-12-14T10:30:30Z"), jamais en nombre
            assertThat(Instant.parse(json.get("occurredAt").asString())).isNotNull();
            JsonNode example = EventExamples.read(sample.getKey());
            assertThat(example.get("version").asInt()).as("exemple " + sample.getKey()).isEqualTo(1);
            assertThat(example.get("type").asString()).as("exemple " + sample.getKey()).isEqualTo(sample.getKey());
        }
    }

    @Test
    void les_dates_des_donnees_sont_du_texte_iso_8601() {
        JsonNode json = mapper.valueToTree(EventEnvelope.of(Topics.DONATION_RESERVED,
                new DonationReserved(DONATION, RESERVATION, DONOR, ASSOCIATION, NOW), "trace"));

        assertThat(json.get("data").get("expiresAt").asString()).isEqualTo("2026-12-14T10:15:30Z");
    }

    @Test
    void aucun_evenement_ne_contient_de_telephone_ni_d_email() throws Exception {
        for (String topic : EventExamples.topics()) {
            assertThat(fieldNames(EventExamples.read(topic))).as(topic)
                    .noneMatch(name -> name.matches("(?i).*(phone|telephone|mail).*"));
        }
    }

    @Test
    void un_champ_renomme_ou_supprime_est_detecte() throws Exception {
        JsonNode reference = mapper.readTree("{\"data\":{\"donationId\":\"a\",\"title\":\"b\"}}");

        assertThat(EventExamples.shapeDifferences("x", reference, mapper.readTree("{\"data\":{\"donationId\":\"a\"}}")))
                .containsExactly("x.data.title : champ du contrat absent");
        assertThat(EventExamples.shapeDifferences("x", reference,
                mapper.readTree("{\"data\":{\"donationId\":\"a\",\"titre\":\"b\"}}")))
                .hasSize(2);
        assertThat(EventExamples.shapeDifferences("x", reference,
                mapper.readTree("{\"data\":{\"donationId\":1,\"title\":\"b\"}}")))
                .containsExactly("x.data.donationId : type NUMBER au lieu de STRING");
    }

    @Test
    void un_champ_ajoute_oblige_a_mettre_a_jour_le_contrat() throws Exception {
        JsonNode reference = mapper.readTree("{\"data\":{\"donationId\":\"a\"}}");

        assertThat(EventExamples.shapeDifferences("x", reference,
                mapper.readTree("{\"data\":{\"donationId\":\"a\",\"nouveau\":true}}")))
                .containsExactly("x.data.nouveau : champ absent du contrat (à ajouter dans docs/events)");
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.properties().forEach(entry -> {
            names.add(entry.getKey());
            names.addAll(fieldNames(entry.getValue()));
        });
        for (int i = 0; i < node.size() && node.isArray(); i++) {
            names.addAll(fieldNames(node.get(i)));
        }
        return names;
    }
}
