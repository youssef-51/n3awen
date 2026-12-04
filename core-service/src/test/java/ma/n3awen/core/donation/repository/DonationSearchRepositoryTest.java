package ma.n3awen.core.donation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.dto.DonationSearchCriteria;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test de proximité sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) :
 * un don à 4,9 km est trouvé avec un rayon de 5 km, un don à 5,1 km ne l'est pas.
 */
@Testcontainers(disabledWithoutDocker = true)
class DonationSearchRepositoryTest {

    private static final double CENTER_LAT = 31.63;
    private static final double CENTER_LNG = -8.0;
    /** 1° de latitude ≈ 111,19 km. */
    private static final double KM_IN_DEGREES = 1 / 111.19;

    private static GenericContainer<?> postgres;
    private static DonationSearchRepository repository;

    @BeforeAll
    static void start() throws Exception {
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

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url + "?currentSchema=core,public", "test", "test");
        repository = new DonationSearchRepository(JdbcClient.create(dataSource));

        try (Connection c = dataSource.getConnection()) {
            UUID donor = UUID.randomUUID();
            insertDonor(c, donor);
            insertDonation(c, donor, "À 4,9 km", 4.9);
            insertDonation(c, donor, "À 5,1 km", 5.1);
            insertDonation(c, donor, "À 1 km", 1.0);
        }
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void insertDonor(Connection c, UUID id) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, 'DONOR', 'ACTIVE', 'Donateur', 'd@test.ma', TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326) AS public.geography))
                """)) {
            ps.setObject(1, id);
            ps.setDouble(2, CENTER_LNG);
            ps.setDouble(3, CENTER_LAT);
            ps.executeUpdate();
        }
    }

    /** Don placé plein nord du centre, à la distance indiquée. */
    private static void insertDonation(Connection c, UUID donor, String title, double km) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, ?, 'PLAT', 10, 5, CAST(public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326) AS public.geography),
                        now() + interval '3 hours', 'AVAILABLE')
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, donor);
            ps.setString(3, title);
            ps.setDouble(4, CENTER_LNG);
            ps.setDouble(5, CENTER_LAT + km * KM_IN_DEGREES);
            ps.executeUpdate();
        }
    }

    private List<DonationDetailResponse> search(int radiusKm) {
        var criteria = new DonationSearchCriteria(CENTER_LAT, CENTER_LNG, radiusKm, null, false, "distance", 0, 20);
        return repository.search(criteria, Instant.now(), null);
    }

    @Test
    void radius_5km_includes_4_9km_and_excludes_5_1km_sorted_by_distance() {
        var titles = search(5).stream().map(DonationDetailResponse::title).toList();

        assertThat(titles).containsExactly("À 1 km", "À 4,9 km");
    }

    @Test
    void radius_1km_returns_only_the_nearest_donation_with_its_distance() {
        var result = search(1);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).distanceKm()).isBetween(0.95, 1.05);
    }

    @Test
    void count_matches_search() {
        var criteria = new DonationSearchCriteria(CENTER_LAT, CENTER_LNG, 5, null, false, "distance", 0, 20);
        assertThat(repository.count(criteria, Instant.now(), null)).isEqualTo(2);
    }
}
