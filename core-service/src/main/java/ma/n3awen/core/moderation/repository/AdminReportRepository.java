package ma.n3awen.core.moderation.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.dto.AdminReportResponse;
import ma.n3awen.core.moderation.model.ReportStatus;
import ma.n3awen.core.user.model.UserType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** File de modération (US-28) : lecture des signalements et changement de leur état, en SQL natif. */
@Repository
@RequiredArgsConstructor
public class AdminReportRepository {

    private final JdbcClient jdbc;

    /** En attente : les plus anciens d'abord (file d'attente) ; sinon, les plus récents d'abord (historique). */
    public List<AdminReportResponse> search(ReportStatus status, int limit, long offset) {
        String order = status == ReportStatus.OPEN ? "r.created_at ASC, r.id" : "r.created_at DESC, r.id";
        return jdbc.sql("""
                SELECT r.id, r.donation_id, d.title AS donation_title, d.status AS donation_status,
                       r.reporter_id, u.name AS reporter_name, u.type AS reporter_type,
                       r.reason, r.comment, r.status, r.created_at
                FROM reports r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = r.reporter_id
                WHERE r.status = :status
                ORDER BY %s
                LIMIT :limit OFFSET :offset
                """.formatted(order))
                .param("status", status.name())
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, i) -> new AdminReportResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getString("donation_title"),
                        DonationStatus.valueOf(rs.getString("donation_status")),
                        rs.getObject("reporter_id", UUID.class),
                        rs.getString("reporter_name"),
                        UserType.valueOf(rs.getString("reporter_type")),
                        rs.getString("reason"),
                        rs.getString("comment"),
                        ReportStatus.valueOf(rs.getString("status")),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    public long count(ReportStatus status) {
        return jdbc.sql("SELECT count(*) FROM reports WHERE status = :status")
                .param("status", status.name())
                .query((rs, i) -> rs.getLong(1))
                .single();
    }

    /** Un signalement avec ce qu'il faut pour décider et prévenir : le don, son titre, qui a signalé. */
    public record LockedReport(ReportStatus status, UUID donationId, String donationTitle, UUID reporterId,
                               UserType reporterType) {
    }

    /** Une ligne clôturée en bloc : de quoi prévenir celui qui avait signalé. */
    public record ResolvedReport(UUID id, UUID reporterId) {
    }

    /** Lit le signalement en verrouillant sa ligne : deux décisions simultanées passent l'une après l'autre. */
    public Optional<LockedReport> lockReport(UUID reportId) {
        return jdbc.sql("""
                SELECT r.status, r.donation_id, r.reporter_id, d.title, u.type AS reporter_type
                FROM reports r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = r.reporter_id
                WHERE r.id = :id
                FOR UPDATE OF r
                """)
                .param("id", reportId)
                .query((rs, i) -> new LockedReport(
                        ReportStatus.valueOf(rs.getString("status")),
                        rs.getObject("donation_id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("reporter_id", UUID.class),
                        UserType.valueOf(rs.getString("reporter_type"))))
                .optional();
    }

    public void setStatus(UUID reportId, ReportStatus status) {
        jdbc.sql("UPDATE reports SET status = :status WHERE id = :id")
                .param("id", reportId)
                .param("status", status.name())
                .update();
    }

    /** Clôt d'un coup les signalements en attente d'un don (masqué, supprimé ou rétabli par l'admin). */
    public List<ResolvedReport> resolveOpenForDonation(UUID donationId, ReportStatus status) {
        return jdbc.sql("""
                UPDATE reports SET status = :status
                WHERE donation_id = :donation AND status = 'OPEN'
                RETURNING id, reporter_id
                """)
                .param("donation", donationId)
                .param("status", status.name())
                .query((rs, i) -> new ResolvedReport(rs.getObject("id", UUID.class),
                        rs.getObject("reporter_id", UUID.class)))
                .list();
    }
}
