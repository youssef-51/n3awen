package ma.n3awen.core.user.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Ce qu'il advient des dons et des réservations en cours quand un compte est suspendu ou banni (US-05).
 * Chaque méthode est un seul SQL : les lignes sont modifiées atomiquement et on récupère exactement celles
 * qui ont changé, pour n'émettre d'événement que pour elles.
 */
@Repository
@RequiredArgsConstructor
public class AccountCleanupRepository {

    /** Don annulé ; associationId et reservationId sont renseignés si une réservation active a été annulée avec lui. */
    public record CancelledDonation(UUID donationId, UUID donorId, UUID associationId, UUID reservationId) {
    }

    /** Réservation annulée dont le don est redevenu disponible. */
    public record CancelledReservation(UUID reservationId, UUID donationId, UUID donorId) {
    }

    private final JdbcClient jdbc;

    /** Dons AVAILABLE ou RESERVED du donateur -> CANCELLED, avec leur réservation ACTIVE -> CANCELLED. */
    public List<CancelledDonation> cancelDonorDonations(UUID donorId, Instant now) {
        return jdbc.sql("""
                WITH cancelled AS (
                    UPDATE donations
                    SET status = 'CANCELLED', version = version + 1, updated_at = :now
                    WHERE donor_id = :donor AND status IN ('AVAILABLE', 'RESERVED')
                    RETURNING id, donor_id),
                res AS (
                    UPDATE reservations r
                    SET status = 'CANCELLED'
                    FROM cancelled c
                    WHERE r.donation_id = c.id AND r.status = 'ACTIVE'
                    RETURNING r.id, r.donation_id, r.association_id)
                SELECT c.id AS donation_id, c.donor_id, res.association_id, res.id AS reservation_id
                FROM cancelled c LEFT JOIN res ON res.donation_id = c.id
                """)
                .param("donor", donorId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> new CancelledDonation(
                        rs.getObject("donation_id", UUID.class),
                        rs.getObject("donor_id", UUID.class),
                        rs.getObject("association_id", UUID.class),
                        rs.getObject("reservation_id", UUID.class)))
                .list();
    }

    /**
     * Réservations ACTIVE de l'association -> CANCELLED (jamais RELEASED : ce n'est pas une non-collecte, aucune
     * pénalité), et leur don RESERVED -> AVAILABLE.
     */
    public List<CancelledReservation> cancelAssociationReservations(UUID associationId, Instant now) {
        return jdbc.sql("""
                WITH cancelled AS (
                    UPDATE reservations
                    SET status = 'CANCELLED'
                    WHERE association_id = :association AND status = 'ACTIVE'
                    RETURNING id, donation_id),
                back AS (
                    UPDATE donations d
                    SET status = 'AVAILABLE', version = d.version + 1, updated_at = :now
                    FROM cancelled c
                    WHERE d.id = c.donation_id AND d.status = 'RESERVED'
                    RETURNING d.id, d.donor_id)
                SELECT c.id AS reservation_id, back.id AS donation_id, back.donor_id
                FROM cancelled c JOIN back ON back.id = c.donation_id
                """)
                .param("association", associationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> new CancelledReservation(
                        rs.getObject("reservation_id", UUID.class),
                        rs.getObject("donation_id", UUID.class),
                        rs.getObject("donor_id", UUID.class)))
                .list();
    }
}
