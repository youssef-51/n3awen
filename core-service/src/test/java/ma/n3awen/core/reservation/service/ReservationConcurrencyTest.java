package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import ma.n3awen.core.donation.repository.DonationStateRepository;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Réservation sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : définition de terminé de N3W-22.
 * 10 threads sur le même don : 1 succès et 9 refus 409 ; même Idempotency-Key deux fois : une seule réservation.
 */
@Testcontainers(disabledWithoutDocker = true)
class ReservationConcurrencyTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static JdbcClient jdbc;

    private static final OutboxService outbox = mock(OutboxService.class);
    private static ReservationService service;

    @BeforeAll
    static void start() {
        postgres = new GenericContainer<>("postgis/postgis:16-3.4")
                .withEnv("POSTGRES_DB", "n3awen")
                .withEnv("POSTGRES_USER", "test")
                .withEnv("POSTGRES_PASSWORD", "test")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));
        postgres.start();

        String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/n3awen";
        Flyway.configure().dataSource(url, "test", "test")
                .schemas("core").defaultSchema("core").createSchemas(true)
                .locations("classpath:db/migration").load().migrate();

        dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");
        jdbc = JdbcClient.create(dataSource);

        var properties = new N3awenProperties(null, null, new N3awenProperties.Reservation(Duration.ofMinutes(15), 3),
                null, null, null, null);
        service = new ReservationService(mock(UserService.class),
                new DonationStateService(new DonationStateRepository(jdbc)),
                new ReservationRepository(jdbc), outbox, new BCryptPasswordEncoder(4), properties, Clock.systemUTC());
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertUser(String type) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', 'Compte', ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    /** created_at 5 h avant maintenant pour respecter chk_donation_expire (expire_at > created_at). */
    private static UUID insertDonation(UUID donor, String expireOffset) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, 'Don', 'PLAT', 10, 5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + CAST(? AS interval), 'AVAILABLE', now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setString(3, expireOffset);
            ps.executeUpdate();
        }
        return id;
    }

    private static long count(String sql, Object param) {
        return jdbc.sql(sql).param(param).query((rs, i) -> rs.getLong(1)).single();
    }

    private static String donationStatus(UUID donationId) {
        return jdbc.sql("SELECT status FROM donations WHERE id = ?").param(donationId)
                .query((rs, i) -> rs.getString(1)).single();
    }

    private record Outcome(boolean success, ErrorCode errorCode) {
    }

    /** Lance toutes les tâches en même temps (barrière de départ) et renvoie leur résultat. */
    private static List<Outcome> runTogether(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    task.call();
                    return new Outcome(true, null);
                } catch (BusinessException e) {
                    return new Outcome(false, e.code());
                }
            }));
        }
        ready.await();
        go.countDown();
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get());
        }
        pool.shutdown();
        return outcomes;
    }

    @Test
    void ten_associations_racing_for_the_same_donation_give_one_success_and_nine_409() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"), "+2 hours");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID association = insertUser("ASSOCIATION");
            tasks.add(() -> service.reserve(association, donation, UUID.randomUUID()));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertThat(outcomes.stream().filter(Outcome::success)).hasSize(1);
        assertThat(outcomes.stream().filter(o -> !o.success()))
                .hasSize(9)
                .allSatisfy(o -> assertThat(o.errorCode()).isEqualTo(ErrorCode.DONATION_NOT_AVAILABLE));
        assertThat(count("SELECT count(*) FROM reservations WHERE donation_id = ? AND status = 'ACTIVE'", donation))
                .isEqualTo(1);
        assertThat(donationStatus(donation)).isEqualTo("RESERVED");
    }

    @Test
    void ten_clicks_from_the_same_association_with_different_keys_also_give_one_success() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"), "+2 hours");
        UUID association = insertUser("ASSOCIATION");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> service.reserve(association, donation, UUID.randomUUID()));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertThat(outcomes.stream().filter(Outcome::success)).hasSize(1);
        assertThat(count("SELECT count(*) FROM reservations WHERE donation_id = ?", donation)).isEqualTo(1);
    }

    @Test
    void the_same_idempotency_key_sent_twice_returns_the_same_reservation() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"), "+2 hours");
        UUID association = insertUser("ASSOCIATION");
        UUID key = UUID.randomUUID();

        var first = service.reserve(association, donation, key);
        var second = service.reserve(association, donation, key);

        assertThat(first.created()).isTrue();
        assertThat(first.reservation().pickupCode()).matches("\\d{6}");
        assertThat(second.created()).isFalse();
        assertThat(second.reservation().id()).isEqualTo(first.reservation().id());
        assertThat(second.reservation().pickupCode()).isNull();
        assertThat(count("SELECT count(*) FROM reservations WHERE donation_id = ?", donation)).isEqualTo(1);
        // La base ne contient que le hash BCrypt du code, jamais le code lui-même.
        assertThat(jdbc.sql("SELECT pickup_code_hash FROM reservations WHERE donation_id = ?").param(donation)
                .query((rs, i) -> rs.getString(1)).single())
                .startsWith("$2")
                .isNotEqualTo(first.reservation().pickupCode());
    }

    @Test
    void the_fourth_active_reservation_of_an_association_is_refused() throws Exception {
        UUID donor = insertUser("DONOR");
        UUID association = insertUser("ASSOCIATION");
        for (int i = 0; i < 3; i++) {
            service.reserve(association, insertDonation(donor, "+2 hours"), UUID.randomUUID());
        }
        UUID fourth = insertDonation(donor, "+2 hours");

        assertThatThrownBy(() -> service.reserve(association, fourth, UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.TOO_MANY_ACTIVE_RESERVATIONS));
        assertThat(donationStatus(fourth)).isEqualTo("AVAILABLE");
    }

    @Test
    void an_expired_donation_cannot_be_reserved_and_an_unknown_one_is_404() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"), "-1 hour");
        UUID association = insertUser("ASSOCIATION");

        assertThatThrownBy(() -> service.reserve(association, donation, UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_AVAILABLE));
        assertThatThrownBy(() -> service.reserve(association, UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DONATION_NOT_FOUND));
    }

    @Test
    void the_event_is_published_once_per_successful_reservation() throws Exception {
        UUID donation = insertDonation(insertUser("DONOR"), "+2 hours");
        UUID association = insertUser("ASSOCIATION");
        UUID key = UUID.randomUUID();
        org.mockito.Mockito.clearInvocations(outbox);

        service.reserve(association, donation, key);
        service.reserve(association, donation, key); // rejeu : pas de second événement

        verify(outbox, times(1)).publish(any(), any(), any());
    }
}
