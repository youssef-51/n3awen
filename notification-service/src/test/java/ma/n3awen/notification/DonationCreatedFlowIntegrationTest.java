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
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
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
    }

    @MockitoBean
    JwtDecoder jwtDecoder;

    @LocalServerPort
    int port;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    JdbcClient jdbc;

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
}
