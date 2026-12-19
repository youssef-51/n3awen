package ma.n3awen.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import ma.n3awen.notification.service.ProcessedEventsCleanupJob;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Scénario 2 de la démo, de Kafka jusqu'au WebSocket, sur un vrai PostgreSQL, un vrai Kafka et un vrai serveur STOMP
 * (Docker requis, ignoré sinon) :
 * un événement donation.created arrive, l'association connectée reçoit « Nouveau don à 800 m » sur
 * /user/queue/notifications, la carte reçoit le pin sur /topic/donations, l'association hors ligne retrouve sa
 * notification par GET /api/notifications, et un événement livré deux fois ne notifie qu'une fois.
 * Les JWT sont simulés (JwtDecoder remplacé) : la vérification de signature est celle de Spring Security.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DonationCreatedFlowIntegrationTest {

    @Container
    static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:16-alpine")
            .withEnv("POSTGRES_DB", "n3awen")
            .withEnv("POSTGRES_USER", "test")
            .withEnv("POSTGRES_PASSWORD", "test")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://" + POSTGRES.getHost() + ":"
                + POSTGRES.getMappedPort(5432) + "/n3awen?currentSchema=notification");
        registry.add("spring.datasource.username", () -> "test");
        registry.add("spring.datasource.password", () -> "test");
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        // Essais rapprochés pour ne pas attendre 2 s + 6 s + 18 s dans les tests de topic de rejet.
        registry.add("n3awen.kafka.retry.initial-interval", () -> "100ms");
        registry.add("n3awen.kafka.retry.multiplier", () -> "2");
    }

    @MockitoBean
    JwtDecoder jwtDecoder;

    @LocalServerPort
    int port;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProcessedEventsCleanupJob cleanupJob;

    private final UUID connectedAssociation = UUID.randomUUID();
    private final UUID offlineAssociation = UUID.randomUUID();
    private final UUID donor = UUID.randomUUID();

    @BeforeEach
    void tokens() {
        when(jwtDecoder.decode("token-connected")).thenReturn(jwt(connectedAssociation, "ASSOCIATION"));
        when(jwtDecoder.decode("token-offline")).thenReturn(jwt(offlineAssociation, "ASSOCIATION"));
        when(jwtDecoder.decode("token-donor")).thenReturn(jwt(donor, "DONOR"));
    }

    private static Jwt jwt(UUID userId, String role) {
        return Jwt.withTokenValue("t").header("alg", "none").subject(userId.toString()).claim("role", role).build();
    }

    /** Les messages du serveur sont du JSON : on les lit comme du texte. */
    static class JsonAsStringConverter extends StringMessageConverter {
        JsonAsStringConverter() {
            addSupportedMimeTypes(MimeTypeUtils.APPLICATION_JSON);
        }
    }

    private StompSession connect(String token, String destination, BlockingQueue<String> received) throws Exception {
        var client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new JsonAsStringConverter());
        var headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + token);
        StompSession session = client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(),
                headers, new StompSessionHandlerAdapter() { }).get(10, TimeUnit.SECONDS);
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return String.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((String) payload);
            }
        });
        TimeUnit.MILLISECONDS.sleep(500); // laisser le serveur enregistrer l'abonnement avant de publier
        return session;
    }

    private String donationCreated(UUID eventId, UUID donationId) {
        return """
                {"eventId":"%s","type":"donation.created","version":1,"occurredAt":"%s","traceId":null,
                 "data":{"donationId":"%s","donorId":"%s","title":"Couscous du restaurant","type":"PLAT",
                         "weightKg":10.0,"expireAt":"%s","lat":31.6258,"lng":-7.9891,
                         "recipientIds":["%s","%s"],
                         "recipients":[{"associationId":"%s","distanceM":800},{"associationId":"%s","distanceM":3300}]}}
                """.formatted(eventId, Instant.now(), donationId, donor, Instant.now().plusSeconds(10_800),
                connectedAssociation, offlineAssociation, connectedAssociation, offlineAssociation);
    }

    private long notificationsOf(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :id").param("id", userId)
                .query((rs, i) -> rs.getLong(1)).single();
    }

    private long notificationsOf(UUID userId, UUID donationId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :user AND donation_id = :donation")
                .param("user", userId).param("donation", donationId).query((rs, i) -> rs.getLong(1)).single();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void a_new_donation_notifies_the_connected_association_live_and_the_offline_one_on_reconnection()
            throws Exception {
        var personal = new LinkedBlockingQueue<String>();
        var pins = new LinkedBlockingQueue<String>();
        var connected = connect("token-connected", "/user/queue/notifications", personal);
        var mapSession = connect("token-connected", "/topic/donations", pins);
        UUID eventId = UUID.randomUUID();
        UUID donationId = UUID.randomUUID();

        long sentAt = System.nanoTime();
        kafka.send("donation.created", donationId.toString(), donationCreated(eventId, donationId)).get();

        String notification = personal.poll(15, TimeUnit.SECONDS);
        Duration delay = Duration.ofNanos(System.nanoTime() - sentAt);
        System.out.println("Délai Kafka -> WebSocket mesuré : " + delay.toMillis() + " ms");
        assertThat(notification).as("notification personnelle reçue").isNotNull();
        assertThat(notification).contains("\"distanceM\":800").contains(donationId.toString())
                .contains("Nouveau don à 800 m : Couscous du restaurant");
        assertThat(delay).isLessThan(Duration.ofSeconds(5));
        String pin = pins.poll(5, TimeUnit.SECONDS);
        assertThat(pin).as("pin de carte reçu").isNotNull();
        assertThat(pin).contains(donationId.toString()).contains("\"status\":\"AVAILABLE\"")
                .doesNotContain("Couscous"); // aucune donnée personnelle sur le canal public

        // Les deux associations ont leur notification enregistrée, connectée ou non.
        assertThat(notificationsOf(connectedAssociation)).isEqualTo(1);
        assertThat(notificationsOf(offlineAssociation)).isEqualTo(1);
        var onReconnection = get("/api/notifications", "token-offline");
        assertThat(onReconnection.statusCode()).isEqualTo(200);
        assertThat(onReconnection.body()).contains("Nouveau don à 3,3 km : Couscous du restaurant")
                .contains("\"read\":false");

        // Un événement livré deux fois par Kafka ne notifie qu'une fois.
        kafka.send("donation.created", donationId.toString(), donationCreated(eventId, donationId)).get();
        assertThat(personal.poll(3, TimeUnit.SECONDS)).as("pas de doublon").isNull();
        assertThat(notificationsOf(connectedAssociation)).isEqualTo(1);

        connected.disconnect();
        mapSession.disconnect();
    }

    @Test
    void the_notification_list_requires_a_token_and_only_shows_my_own_notifications() throws Exception {
        assertThat(get("/api/notifications", null).statusCode()).isEqualTo(401);

        var donorView = get("/api/notifications", "token-donor");
        assertThat(donorView.statusCode()).isEqualTo(200);
        assertThat(donorView.body()).contains("\"content\":[]");
    }

    // --- N3W-33 : erreurs, topic de rejet (DLT) et nettoyage ---------------------------------------------

    /** Lit donation.created.DLT depuis le début et rend le message de cette clé (null après 20 s). */
    private ConsumerRecord<String, String> awaitDeadLetter(String key) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlt-test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (var consumer = new KafkaConsumer<String, String>(config)) {
            consumer.subscribe(List.of("donation.created.DLT"));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(record.key())) {
                        return record;
                    }
                }
            }
        }
        return null;
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        var header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private void awaitNotifications(UUID userId, long expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (notificationsOf(userId) != expected && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(100);
        }
        assertThat(notificationsOf(userId)).isEqualTo(expected);
    }

    private long processed(UUID eventId) {
        return jdbc.sql("SELECT count(*) FROM processed_events WHERE event_id = :id").param("id", eventId)
                .query((rs, i) -> rs.getLong(1)).single();
    }

    @Test
    void the_same_event_delivered_twice_by_kafka_creates_a_single_notification() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID donationId = UUID.randomUUID();
        UUID laterDonation = UUID.randomUUID();
        String key = donationId.toString();

        kafka.send("donation.created", key, donationCreated(eventId, donationId)).get();
        kafka.send("donation.created", key, donationCreated(eventId, donationId)).get(); // même eventId : doublon
        // Même clé donc même partition : cet événement est lu après les deux copies. Quand sa notification existe,
        // les copies ont forcément été traitées, et le total ne peut plus bouger.
        kafka.send("donation.created", key, donationCreated(UUID.randomUUID(), laterDonation)).get();

        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (notificationsOf(connectedAssociation, laterDonation) == 0 && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(100);
        }

        assertThat(notificationsOf(connectedAssociation, laterDonation)).as("événement suivant traité").isEqualTo(1);
        assertThat(notificationsOf(connectedAssociation, donationId)).as("doublon ignoré").isEqualTo(1);
        assertThat(notificationsOf(offlineAssociation, donationId)).isEqualTo(1);
        assertThat(processed(eventId)).isEqualTo(1);
    }

    @Test
    void an_unreadable_message_goes_straight_to_the_dlt_and_does_not_block_the_next_event() throws Exception {
        UUID poisonKey = UUID.randomUUID();
        kafka.send("donation.created", poisonKey.toString(), "ceci n'est pas du JSON").get();

        var rejected = awaitDeadLetter(poisonKey.toString());

        assertThat(rejected).as("message dans donation.created.DLT").isNotNull();
        assertThat(rejected.value()).isEqualTo("ceci n'est pas du JSON");           // message d'origine intact
        assertThat(header(rejected, KafkaHeaders.DLT_ORIGINAL_TOPIC)).isEqualTo("donation.created");
        assertThat(header(rejected, KafkaHeaders.DLT_EXCEPTION_MESSAGE)).isNotBlank(); // raison de l'échec

        // Même clé, donc même partition : l'événement valide suivant est bien traité.
        UUID donationId = UUID.randomUUID();
        kafka.send("donation.created", poisonKey.toString(), donationCreated(UUID.randomUUID(), donationId)).get();
        awaitNotifications(connectedAssociation, 1);
    }

    @Test
    void an_event_that_keeps_failing_is_retried_then_dead_lettered_and_is_not_marked_as_processed()
            throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID donationId = UUID.randomUUID();
        // JSON valide mais sans identifiant d'association : l'écriture de la notification échoue à chaque essai.
        String failing = donationCreated(eventId, donationId)
                .replace(connectedAssociation.toString(), "null").replaceAll("\"null\"", "null");
        kafka.send("donation.created", donationId.toString(), failing).get();

        var rejected = awaitDeadLetter(donationId.toString());

        assertThat(rejected).as("message dans donation.created.DLT après les essais").isNotNull();
        assertThat(header(rejected, KafkaHeaders.DLT_ORIGINAL_TOPIC)).isEqualTo("donation.created");
        assertThat(processed(eventId)).as("transaction annulée : l'événement peut être rejoué").isZero();
        assertThat(notificationsOf(offlineAssociation)).isZero();
    }

    @Test
    void processed_events_older_than_the_retention_are_forgotten_and_recent_ones_are_kept() {
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        jdbc.sql("INSERT INTO processed_events (event_id, processed_at) VALUES (:id, now() - interval '8 days')")
                .param("id", old).update();
        jdbc.sql("INSERT INTO processed_events (event_id, processed_at) VALUES (:id, now() - interval '1 day')")
                .param("id", recent).update();

        cleanupJob.purge();

        assertThat(processed(old)).isZero();
        assertThat(processed(recent)).isEqualTo(1);
    }

    @Test
    void notifications_older_than_90_days_are_deleted_and_recent_ones_are_kept() {
        UUID user = UUID.randomUUID();
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        insertNotification(old, user, "91 days");
        insertNotification(recent, user, "89 days");

        cleanupJob.purge();

        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE id = :id").param("id", old)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE id = :id").param("id", recent)
                .query(Long.class).single()).isEqualTo(1);
    }

    private void insertNotification(UUID id, UUID user, String age) {
        jdbc.sql("INSERT INTO notifications (id, user_id, type, title, message, created_at) "
                        + "VALUES (:id, :user, 'TEST', 't', 'm', now() - CAST(:age AS interval))")
                .param("id", id).param("user", user).param("age", age).update();
    }

    // --- N3W-31 : cycle de vie d'un don en temps réel ----------------------------------------------------

    private String donationReserved(UUID eventId, UUID donationId, Instant at) {
        return """
                {"eventId":"%s","type":"donation.reserved","version":1,"occurredAt":"%s","traceId":null,
                 "data":{"donationId":"%s","reservationId":"%s","donorId":"%s","associationId":"%s","expiresAt":"%s"}}
                """.formatted(eventId, at, donationId, UUID.randomUUID(), donor, connectedAssociation,
                at.plusSeconds(900));
    }

    private static String pollContaining(BlockingQueue<String> queue, String text, long seconds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            String message = queue.poll(500, TimeUnit.MILLISECONDS);
            if (message != null && message.contains(text)) {
                return message;
            }
        }
        return null;
    }

    @Test
    void a_reservation_notifies_the_donor_live_and_the_association_map_only_sees_the_status() throws Exception {
        UUID donationId = UUID.randomUUID();
        kafka.send("donation.created", donationId.toString(), donationCreated(UUID.randomUUID(), donationId)).get();
        awaitNotifications(connectedAssociation, 1);   // le titre du don est maintenant connu du service

        var donorQueue = new LinkedBlockingQueue<String>();
        var associationQueue = new LinkedBlockingQueue<String>();
        var pins = new LinkedBlockingQueue<String>();
        var donorSession = connect("token-donor", "/user/queue/notifications", donorQueue);
        var associationSession = connect("token-connected", "/user/queue/notifications", associationQueue);
        var mapSession = connect("token-connected", "/topic/donations", pins);

        UUID eventId = UUID.randomUUID();
        kafka.send("donation.reserved", donationId.toString(),
                donationReserved(eventId, donationId, Instant.now())).get();

        String message = pollContaining(donorQueue, "donation.reserved", 15);
        assertThat(message).as("le donateur reçoit la notification").isNotNull();
        assertThat(message).contains("Votre don « Couscous du restaurant » a été réservé")
                .contains("elle a 15 min");
        String pin = pollContaining(pins, "RESERVED", 5);
        assertThat(pin).as("la carte reçoit le nouveau statut").isNotNull();
        assertThat(pin).contains(donationId.toString()).doesNotContain("Couscous").doesNotContain(donor.toString());
        assertThat(pollContaining(associationQueue, "donation.reserved", 2))
                .as("l'association n'est pas notifiée de sa propre réservation").isNull();

        // Enregistrée pour le donateur, retrouvée par GET /api/notifications, et un doublon ne notifie pas deux fois.
        assertThat(notificationsOf(donor)).isEqualTo(1);
        assertThat(get("/api/notifications", "token-donor").body()).contains("a été réservé");
        kafka.send("donation.reserved", donationId.toString(),
                donationReserved(eventId, donationId, Instant.now())).get();
        assertThat(pollContaining(donorQueue, "donation.reserved", 3)).as("pas de doublon").isNull();
        assertThat(notificationsOf(donor)).isEqualTo(1);

        donorSession.disconnect();
        associationSession.disconnect();
        mapSession.disconnect();
    }

    @Test
    void a_donor_cannot_subscribe_to_the_public_donation_feed() throws Exception {
        var queue = new LinkedBlockingQueue<String>();
        var session = connect("token-donor", "/topic/donations", queue);   // abonnement refusé par le serveur

        UUID donationId = UUID.randomUUID();
        kafka.send("donation.created", donationId.toString(), donationCreated(UUID.randomUUID(), donationId)).get();

        assertThat(queue.poll(3, TimeUnit.SECONDS)).isNull();
        assertThat(session).isNotNull();
    }
}
