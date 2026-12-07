package ma.n3awen.core.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.MyReservationsRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/** « Mes collectes » sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) : jointures, tri, pagination, isolation. */
@Testcontainers(disabledWithoutDocker = true)
class MyReservationsRepositoryIntegrationTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static MyReservationsRepository repository;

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
        repository = new MyReservationsRepository(JdbcClient.create(dataSource));
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static UUID insertUser(String type, String name) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                     VALUES (?, ?, 'ACTIVE', ?, ?, TRUE, 'x',
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                     """)) {
            ps.setObject(1, id);
            ps.setString(2, type);
            ps.setString(3, name);
            ps.setString(4, id + "@test.ma");
            ps.executeUpdate();
        }
        return id;
    }

    private static UUID insertDonation(UUID donor, String title) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status, created_at)
                     VALUES (?, ?, ?, 'PLAT', 10, 12.5,
                             CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography),
                             now() + interval '2 hours', 'RESERVED', now() - interval '5 hours')
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donor);
            ps.setString(3, title);
            ps.executeUpdate();
        }
        return id;
    }

    private static UUID insertReservation(UUID donation, UUID association, String status, long reservedMinutesAgo,
                                          boolean collected) throws Exception {
        UUID id = UUID.randomUUID();
        OffsetDateTime reservedAt = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(reservedMinutesAgo);
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status,
                                               pickup_code_hash, reserved_at, expires_at, collected_at)
                     VALUES (?, ?, ?, ?, ?, 'x', ?, ?, ?)
                     """)) {
            ps.setObject(1, id);
            ps.setObject(2, donation);
            ps.setObject(3, association);
            ps.setObject(4, UUID.randomUUID());
            ps.setString(5, status);
            ps.setObject(6, reservedAt);
            ps.setObject(7, reservedAt.plusMinutes(15));
            ps.setObject(8, collected ? reservedAt.plusMinutes(5) : null);
            ps.executeUpdate();
        }
        return id;
    }

    @Test
    void lists_only_the_associations_own_reservations_newest_first_with_donation_and_donor() throws Exception {
        UUID donor = insertUser("DONOR", "Restaurant Al Baraka");
        UUID mine = insertUser("ASSOCIATION", "Association Al Amal");
        UUID other = insertUser("ASSOCIATION", "Association Autre");
        UUID older = insertReservation(insertDonation(donor, "Pain"), mine, "RELEASED", 120, false);
        UUID newer = insertReservation(insertDonation(donor, "Couscous"), mine, "COLLECTED", 30, true);
        insertReservation(insertDonation(donor, "Tajine"), other, "ACTIVE", 10, false);

        var rows = repository.findByAssociation(mine, 20, 0);

        assertThat(rows).extracting("id").containsExactly(newer, older);
        var first = rows.get(0);
        assertThat(first.donationTitle()).isEqualTo("Couscous");
        assertThat(first.donorName()).isEqualTo("Restaurant Al Baraka");
        assertThat(first.weightKg()).isEqualByComparingTo("12.50");
        assertThat(first.status()).isEqualTo(ReservationStatus.COLLECTED);
        assertThat(first.collectedAt()).isNotNull();
        assertThat(rows.get(1).collectedAt()).isNull();
        assertThat(repository.countByAssociation(mine)).isEqualTo(2);
    }

    @Test
    void paginates_with_a_stable_order() throws Exception {
        UUID donor = insertUser("DONOR", "Donateur");
        UUID association = insertUser("ASSOCIATION", "Association");
        for (int i = 0; i < 5; i++) {
            insertReservation(insertDonation(donor, "Don " + i), association, "CANCELLED", 10 + i, false);
        }

        var firstPage = repository.findByAssociation(association, 2, 0);
        var secondPage = repository.findByAssociation(association, 2, 2);
        var lastPage = repository.findByAssociation(association, 2, 4);

        assertThat(firstPage).hasSize(2);
        assertThat(secondPage).hasSize(2);
        assertThat(lastPage).hasSize(1);
        assertThat(firstPage).doesNotContainAnyElementsOf(secondPage);
        assertThat(repository.countByAssociation(association)).isEqualTo(5);
    }
}
