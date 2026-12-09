package ma.n3awen.core.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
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
 * Suspension ou bannissement d'un compte sur un vrai PostgreSQL + PostGIS (Docker requis, ignoré sinon) :
 * ce qui est en cours est traité, ce qui est terminé ne bouge pas, et la liste admin filtre correctement.
 */
@Testcontainers(disabledWithoutDocker = true)
class AccountCleanupRepositoryTest {

    private static GenericContainer<?> postgres;
    private static DriverManagerDataSource dataSource;
    private static AccountCleanupRepository cleanup;
    private static AdminUserRepository adminUsers;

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
        cleanup = new AccountCleanupRepository(JdbcClient.create(dataSource));
        adminUsers = new AdminUserRepository(JdbcClient.create(dataSource));
    }

    @AfterAll
    static void stop() {
        if (postgres != null) {
            postgres.stop();
        }
    }

    private static void exec(String sql, Object... params) throws Exception {
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private static String scalar(String sql, Object id) throws Exception {
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getString(1);
        }
    }

    private static UUID user(String type, String status) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO users (id, type, status, name, email, email_verified, password_hash, location)
                VALUES (?, ?, ?, ?, ?, TRUE, 'x',
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-8.0, 31.63), 4326) AS public.geography))
                """, id, type, status, "Compte " + id, id + "@test.ma");
        return id;
    }

    private static UUID donation(UUID donor, String status) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, location, expire_at, status)
                VALUES (?, ?, 'Couscous', 'PLAT', 10, 5,
                        CAST(public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326) AS public.geography),
                        now() + interval '2 hours', ?)
                """, id, donor, status);
        return id;
    }

    private static UUID reservation(UUID donation, UUID association, String status) throws Exception {
        UUID id = UUID.randomUUID();
        exec("""
                INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status, pickup_code_hash,
                                          reserved_at, expires_at)
                VALUES (?, ?, ?, ?, ?, 'h', now(), now() + interval '30 minutes')
                """, id, donation, association, UUID.randomUUID(), status);
        return id;
    }

    @Test
    void a_suspended_donors_online_donations_are_cancelled_with_their_active_reservation() throws Exception {
        UUID donor = user("DONOR", "SUSPENDED");
        UUID association = user("ASSOCIATION", "ACTIVE");
        UUID available = donation(donor, "AVAILABLE");
        UUID reserved = donation(donor, "RESERVED");
        UUID collected = donation(donor, "COLLECTED");
        UUID expired = donation(donor, "EXPIRED");
        UUID activeReservation = reservation(reserved, association, "ACTIVE");
        UUID oldReservation = reservation(collected, association, "COLLECTED");
        UUID otherDonor = user("DONOR", "ACTIVE");
        UUID othersDonation = donation(otherDonor, "AVAILABLE");

        var cancelled = cleanup.cancelDonorDonations(donor, Instant.now());

        assertThat(cancelled).extracting(AccountCleanupRepository.CancelledDonation::donationId)
                .containsExactlyInAnyOrder(available, reserved);
        var withReservation = cancelled.stream().filter(c -> c.donationId().equals(reserved)).findFirst().orElseThrow();
        assertThat(withReservation.associationId()).isEqualTo(association);
        assertThat(withReservation.reservationId()).isEqualTo(activeReservation);
        var alone = cancelled.stream().filter(c -> c.donationId().equals(available)).findFirst().orElseThrow();
        assertThat(alone.associationId()).isNull();
        assertThat(alone.reservationId()).isNull();

        assertThat(scalar("SELECT status FROM donations WHERE id = ?", available)).isEqualTo("CANCELLED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", reserved)).isEqualTo("CANCELLED");
        assertThat(scalar("SELECT status FROM reservations WHERE id = ?", activeReservation)).isEqualTo("CANCELLED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", collected)).isEqualTo("COLLECTED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", expired)).isEqualTo("EXPIRED");
        assertThat(scalar("SELECT status FROM reservations WHERE id = ?", oldReservation)).isEqualTo("COLLECTED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", othersDonation)).isEqualTo("AVAILABLE");
        assertThat(cleanup.cancelDonorDonations(donor, Instant.now())).isEmpty(); // rien à refaire
    }

    @Test
    void a_banned_associations_reservations_are_cancelled_without_penalty_and_donations_come_back() throws Exception {
        UUID donor = user("DONOR", "ACTIVE");
        UUID association = user("ASSOCIATION", "BANNED");
        UUID otherAssociation = user("ASSOCIATION", "ACTIVE");
        UUID inProgress = donation(donor, "RESERVED");
        UUID done = donation(donor, "COLLECTED");
        UUID othersDonation = donation(donor, "RESERVED");
        UUID active = reservation(inProgress, association, "ACTIVE");
        UUID finished = reservation(done, association, "COLLECTED");
        UUID othersReservation = reservation(othersDonation, otherAssociation, "ACTIVE");

        var cancelled = cleanup.cancelAssociationReservations(association, Instant.now());

        assertThat(cancelled).singleElement().satisfies(c -> {
            assertThat(c.reservationId()).isEqualTo(active);
            assertThat(c.donationId()).isEqualTo(inProgress);
            assertThat(c.donorId()).isEqualTo(donor);
        });
        assertThat(scalar("SELECT status FROM reservations WHERE id = ?", active)).isEqualTo("CANCELLED"); // pas RELEASED
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", inProgress)).isEqualTo("AVAILABLE");
        assertThat(scalar("SELECT status FROM reservations WHERE id = ?", finished)).isEqualTo("COLLECTED");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", done)).isEqualTo("COLLECTED");
        assertThat(scalar("SELECT status FROM reservations WHERE id = ?", othersReservation)).isEqualTo("ACTIVE");
        assertThat(scalar("SELECT status FROM donations WHERE id = ?", othersDonation)).isEqualTo("RESERVED");
    }

    @Test
    void the_admin_list_filters_by_type_and_status_and_pages() throws Exception {
        UUID suspendedDonor = user("DONOR", "SUSPENDED");
        UUID suspendedAssociation = user("ASSOCIATION", "SUSPENDED");
        exec("""
                INSERT INTO association_profiles (user_id, legal_name, registration_number, verification_status)
                VALUES (?, 'Al Amal', 'REC-39', 'APPROVED')
                """, suspendedAssociation);

        var suspended = adminUsers.search(null, ma.n3awen.core.user.model.AccountStatus.SUSPENDED, 50, 0);
        assertThat(suspended).extracting(ma.n3awen.core.user.dto.AdminUserResponse::id)
                .contains(suspendedDonor, suspendedAssociation);
        assertThat(suspended).allSatisfy(u ->
                assertThat(u.status()).isEqualTo(ma.n3awen.core.user.model.AccountStatus.SUSPENDED));
        var association = suspended.stream().filter(u -> u.id().equals(suspendedAssociation)).findFirst().orElseThrow();
        assertThat(association.legalName()).isEqualTo("Al Amal");
        assertThat(association.verificationStatus()).isEqualTo(ma.n3awen.core.user.model.VerificationStatus.APPROVED);
        var donor = suspended.stream().filter(u -> u.id().equals(suspendedDonor)).findFirst().orElseThrow();
        assertThat(donor.legalName()).isNull();

        var onlyAssociations = adminUsers.search(ma.n3awen.core.user.model.UserType.ASSOCIATION,
                ma.n3awen.core.user.model.AccountStatus.SUSPENDED, 50, 0);
        assertThat(onlyAssociations).extracting(ma.n3awen.core.user.dto.AdminUserResponse::id)
                .contains(suspendedAssociation).doesNotContain(suspendedDonor);

        assertThat(adminUsers.count(null, null)).isGreaterThanOrEqualTo(2);
        assertThat(adminUsers.search(null, null, 1, 0)).hasSize(1);
    }
}
