package ma.n3awen.core.reservation.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.MyReservationResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Réservations d'une association avec le don et son donateur (« Mes collectes »). Lecture seule. */
@Repository
@RequiredArgsConstructor
public class MyReservationsRepository {

    private final JdbcClient jdbc;

    /** De la plus récente à la plus ancienne (index idx_reservations_association). */
    public List<MyReservationResponse> findByAssociation(UUID associationId, int size, int offset) {
        return jdbc.sql("""
                SELECT r.id, r.donation_id, d.title, u.name AS donor_name, d.weight_kg, r.status,
                       r.reserved_at, r.expires_at, r.collected_at, r.dispute_status
                FROM reservations r
                JOIN donations d ON d.id = r.donation_id
                JOIN users u ON u.id = d.donor_id
                WHERE r.association_id = :association
                ORDER BY r.reserved_at DESC, r.id
                LIMIT :size OFFSET :offset
                """)
                .param("association", associationId)
                .param("size", size)
                .param("offset", offset)
                .query((rs, rowNum) -> {
                    OffsetDateTime collectedAt = rs.getObject("collected_at", OffsetDateTime.class);
                    return new MyReservationResponse(
                            rs.getObject("id", UUID.class),
                            rs.getObject("donation_id", UUID.class),
                            rs.getString("title"),
                            rs.getString("donor_name"),
                            rs.getBigDecimal("weight_kg"),
                            ReservationStatus.valueOf(rs.getString("status")),
                            rs.getObject("reserved_at", OffsetDateTime.class).toInstant(),
                            rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                            collectedAt == null ? null : collectedAt.toInstant(),
                            rs.getString("dispute_status"),
                            false);
                })
                .list();
    }

    public long countByAssociation(UUID associationId) {
        return jdbc.sql("SELECT count(*) FROM reservations WHERE association_id = :association")
                .param("association", associationId)
                .query((rs, rowNum) -> rs.getLong(1))
                .single();
    }
}
