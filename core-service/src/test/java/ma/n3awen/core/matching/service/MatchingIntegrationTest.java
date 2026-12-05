package ma.n3awen.core.matching.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.repository.MatchingRepository;
import ma.n3awen.core.user.model.GeoPoint;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Définition de terminé de N3W-29 sur un vrai PostgreSQL + PostGIS et un vrai Redis (Docker requis, ignoré sinon).
 *
 * <p>Distances : un degré de latitude vaut environ 111,2 km sur la sphère (Redis) et 110,9 km sur l'ellipsoïde
 * (PostGIS). Un décalage plein nord de 0,0442° donne 4,90 à 4,92 km et de 0,0460° donne 5,10 à 5,12 km avec les deux
 * calculs : les deux côtés de la limite de 5 km sont donc sans ambiguïté.
 *
 * <p>Chaque test travaille autour de son propre centre géographique : l'ordre d'exécution n'a pas d'importance.
 */
@Testcontainers(disabledWithoutDocker = true)
class MatchingIntegrationTest {

    private static final double AT_4_9_KM = 0.0442;
    private static final double AT_5_1_KM = 0.0460;

    private static GenericContainer<?> postgres;
    private static GenericContainer<?> redisContainer;
    private static DriverManagerDataSource dataSource;
    private static LettuceConnectionFactory redisFactory;
    private static StringRedisTemplate redis;
    private static MatchingRepository repository;
    private static MatchingService matching;

    @BeforeAll
    static void start() {
        postgres = new GenericContainer<>("postgis/postgis:16-3.4")
                .withEnv("POSTGRES_DB", "n3awen")
                .withEnv("POSTGRES_USER", "test")
                .withEnv("POSTGRES_PASSWORD", "test")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));
        redisContainer = new GenericContainer<>("redis:7-alpine")
                .withExposedPorts(6379)
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\s", 1));
        postgres.start();
        redisContainer.start();

        String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/n3awen";
        Flyway.configure().dataSource(url, "test", "test")
                .schemas("core").defaultSchema("core").createSchemas(true)
                .locations("classpath:db/migration").load().migrate();
        dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");

        redisFactory = new LettuceConnectionFactory(redisContainer.getHost(), redisContainer.getMappedPort(6379));
        redisFactory.afterPropertiesSet();
        redis = new StringRedisTemplate(redisFactory);

        repository = new MatchingRepository(JdbcClient.create(dataSource));
        matching = new MatchingService(new AssociationGeoIndex(redis), repository);
    }

    @AfterAll
    static void stop() {
        if (redisFactory != null) {
            redisFactory.destroy();
        }
        if (redisContainer != null) {
            redisContainer.stop();
        }
        if (postgres != null) {
            postgres.stop();
        }
    }

    @BeforeEach
    void emptyRedis() {
        try (RedisConnection connection = redisFactory.getConnection()) {
            connection.serverCommands().flushAll();
        }
    }

    private static List<UUID> ids(List<Recipient> recipients) {
        return recipients.stream().map(Recipient::associationId).toList();
    }

    private static UUID insertAssociation(String status, double lat, double lng) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, 'ASSOCIATION', ?, ?, ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, status);
            ps.setString(3, "Association " + id);
            ps.setString(4, id + "@test.ma");
            ps.setDouble(5, lng);
            ps.setDouble(6, lat);
            ps.executeUpdate();
        }
        return id;
    }

    private static void setStatus(UUID id, String status) throws Exception {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("UPDATE users SET status = ? WHERE id = ?")) {
            ps.setString(1, status);
            ps.setObject(2, id);
            ps.executeUpdate();
        }
    }

    @Test
    void a_donation_at_4_9_km_notifies_the_association_and_one_at_5_1_km_does_not() throws Exception {
        double lat = 31.0;
        double lng = -8.0;
        UUID at49 = insertAssociation("ACTIVE", lat + AT_4_9_KM, lng);
        UUID at51 = insertAssociation("ACTIVE", lat + AT_5_1_KM, lng);
        matching.refreshAssociation(at49);
        matching.refreshAssociation(at51);

        var viaRedis = matching.findRecipients(new GeoPoint(lat, lng), 5);
        var viaPostgis = repository.findActiveAssociationsWithin(lat, lng, 5000);

        assertThat(ids(viaRedis)).containsExactly(at49);
        assertThat(ids(viaPostgis)).containsExactly(at49); // le repli PostgreSQL donne la même réponse
        // La distance est celle du message « Nouveau don à 4,9 km » : mètres, arrondis, identiques à 30 m près.
        assertThat(viaRedis.get(0).distanceMeters()).isBetween(4880, 4930);
        assertThat(viaPostgis.get(0).distanceMeters()).isBetween(4880, 4930);
    }

    @Test
    void recipients_are_sorted_from_nearest_to_farthest() throws Exception {
        double lat = 32.0;
        double lng = -8.0;
        UUID far = insertAssociation("ACTIVE", lat + 0.03, lng);      // ~3,3 km
        UUID near = insertAssociation("ACTIVE", lat + 0.005, lng);    // ~0,55 km
        UUID middle = insertAssociation("ACTIVE", lat + 0.015, lng);  // ~1,7 km
        for (UUID id : List.of(far, near, middle)) {
            matching.refreshAssociation(id);
        }

        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(near, middle, far);
        assertThat(ids(repository.findActiveAssociationsWithin(lat, lng, 5000))).containsExactly(near, middle, far);
    }

    @Test
    void only_active_associations_are_indexed() throws Exception {
        double lat = 33.0;
        double lng = -8.0;
        UUID active = insertAssociation("ACTIVE", lat + 0.01, lng);
        UUID pending = insertAssociation("PENDING", lat + 0.01, lng);
        UUID rejected = insertAssociation("REJECTED", lat + 0.01, lng);
        for (UUID id : List.of(active, pending, rejected)) {
            matching.refreshAssociation(id); // PENDING et REJECTED : pas d'ajout
        }

        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(active);
        assertThat(ids(repository.findActiveAssociationsWithin(lat, lng, 5000))).containsExactly(active);
    }

    @Test
    void a_suspended_or_banned_association_is_removed_from_the_index() throws Exception {
        double lat = 34.0;
        double lng = -8.0;
        UUID suspended = insertAssociation("ACTIVE", lat + 0.01, lng);
        UUID banned = insertAssociation("ACTIVE", lat + 0.02, lng);
        UUID staying = insertAssociation("ACTIVE", lat + 0.03, lng);
        for (UUID id : List.of(suspended, banned, staying)) {
            matching.refreshAssociation(id);
        }
        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(suspended, banned, staying);

        setStatus(suspended, "SUSPENDED");
        setStatus(banned, "BANNED");
        matching.refreshAssociation(suspended);
        matching.refreshAssociation(banned);

        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(staying);
    }

    @Test
    void reindexing_rebuilds_an_empty_redis_and_drops_members_that_are_no_longer_active() throws Exception {
        double lat = 35.0;
        double lng = -8.0;
        UUID active = insertAssociation("ACTIVE", lat + 0.01, lng);
        UUID goneInDb = insertAssociation("ACTIVE", lat + 0.02, lng);
        matching.refreshAssociation(goneInDb);                 // indexée, puis devenue inactive sans mise à jour
        setStatus(goneInDb, "SUSPENDED");
        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(goneInDb); // Redis est en retard

        matching.reindexAll();

        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(active);

        emptyRedis();                                          // Redis redémarré sans données
        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).isEmpty();
        matching.reindexAll();
        assertThat(ids(matching.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(active);
    }

    @Test
    void when_redis_is_unreachable_recipients_still_come_from_postgres() throws Exception {
        double lat = 36.0;
        double lng = -8.0;
        UUID active = insertAssociation("ACTIVE", lat + 0.01, lng);
        var brokenRedis = new LettuceConnectionFactory("localhost", 1); // aucun Redis sur ce port
        brokenRedis.afterPropertiesSet();
        try {
            var service = new MatchingService(new AssociationGeoIndex(new StringRedisTemplate(brokenRedis)), repository);

            assertThat(ids(service.findRecipients(new GeoPoint(lat, lng), 5))).containsExactly(active);
        } finally {
            brokenRedis.destroy();
        }
    }
}
