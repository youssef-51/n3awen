package ma.n3awen.core.moderation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.DonationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Signalements de dons (US-28) et masquage automatique, en SQL natif. */
@Repository
@RequiredArgsConstructor
public class ReportRepository {

    /** Le don signalé : son propriétaire et son statut au moment du signalement. */
    public record ReportedDonation(UUID donorId, DonationStatus status, String title) {
    }

    private final JdbcClient jdbc;

    /**
     * Lit le don en verrouillant sa ligne : les signalements d'un même don passent l'un après l'autre, donc le
     * compte « 3 comptes distincts » ne rate jamais le troisième quand deux arrivent en même temps.
     */
    public Optional<ReportedDonation> lockDonation(UUID donationId) {
        return jdbc.sql("SELECT donor_id, status, title FROM donations WHERE id = :id FOR UPDATE")
                .param("id", donationId)
                .query((rs, i) -> new ReportedDonation(rs.getObject("donor_id", UUID.class),
                        DonationStatus.valueOf(rs.getString("status")), rs.getString("title")))
                .optional();
    }

    /** @return false si ce compte a déjà signalé ce don (contrainte unique donation_id + reporter_id) */
    public boolean insert(UUID id, UUID donationId, UUID reporterId, String reason, String comment, Instant now) {
        return jdbc.sql("""
                INSERT INTO reports (id, donation_id, reporter_id, reason, comment, created_at)
                VALUES (:id, :donation, :reporter, :reason, :comment, :now)
                ON CONFLICT ON CONSTRAINT uq_report_once DO NOTHING
                """)
                .param("id", id)
                .param("donation", donationId)
                .param("reporter", reporterId)
                .param("reason", reason)
                .param("comment", comment)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }

    /** Comptes d'association distincts ayant un signalement en attente sur ce don. */
    public int countOpenByAssociations(UUID donationId) {
        return jdbc.sql("""
                SELECT count(DISTINCT r.reporter_id)
                FROM reports r JOIN users u ON u.id = r.reporter_id
                WHERE r.donation_id = :id AND r.status = 'OPEN' AND u.type = 'ASSOCIATION'
                """)
                .param("id", donationId)
                .query((rs, i) -> rs.getInt(1))
                .single();
    }

    /** AVAILABLE -> HIDDEN. Un don réservé, collecté, expiré ou annulé n'est pas masqué. */
    public boolean hideIfAvailable(UUID donationId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'HIDDEN', version = version + 1, updated_at = :now
                WHERE id = :id AND status = 'AVAILABLE'
                """)
                .param("id", donationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }
}
