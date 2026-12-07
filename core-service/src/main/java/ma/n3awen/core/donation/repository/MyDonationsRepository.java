package ma.n3awen.core.donation.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.MyDonationResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Dons d'un donateur avec leur réservation active éventuelle (« Mes dons »). Lecture seule. */
@Repository
@RequiredArgsConstructor
public class MyDonationsRepository {

    private final JdbcClient jdbc;

    /** Du plus récent au plus ancien. Un don a au plus une réservation ACTIVE (index unique partiel). */
    public List<MyDonationResponse> findByDonor(UUID donorId, int size, int offset) {
        return jdbc.sql("""
                SELECT d.id, d.title, d.type, d.quantity, d.weight_kg, d.expire_at, d.status, d.created_at, d.storage, d.allergens,
                       r.id AS reservation_id, r.expires_at AS reservation_expires_at, a.name AS association_name,
                       dr.id AS dispute_reservation_id, da.name AS dispute_association_name, dr.dispute_reason
                FROM donations d
                LEFT JOIN reservations r ON r.donation_id = d.id AND r.status = 'ACTIVE'
                LEFT JOIN users a ON a.id = r.association_id
                LEFT JOIN LATERAL (SELECT id, association_id, dispute_reason FROM reservations
                                   WHERE donation_id = d.id AND dispute_status = 'PENDING'
                                   ORDER BY disputed_at LIMIT 1) dr ON true
                LEFT JOIN users da ON da.id = dr.association_id
                WHERE d.donor_id = :donor
                ORDER BY d.created_at DESC, d.id
                LIMIT :size OFFSET :offset
                """)
                .param("donor", donorId)
                .param("size", size)
                .param("offset", offset)
                .query((rs, rowNum) -> {
                    OffsetDateTime reservationExpiresAt = rs.getObject("reservation_expires_at", OffsetDateTime.class);
                    return new MyDonationResponse(
                            rs.getObject("id", UUID.class),
                            rs.getString("title"),
                            DonationType.valueOf(rs.getString("type")),
                            rs.getInt("quantity"),
                            rs.getBigDecimal("weight_kg"),
                            rs.getObject("expire_at", OffsetDateTime.class).toInstant(),
                            DonationStatus.valueOf(rs.getString("status")),
                            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                            rs.getString("storage") == null ? null : StorageType.valueOf(rs.getString("storage")),
                            toList(rs.getArray("allergens")),
                            rs.getObject("reservation_id", UUID.class),
                            reservationExpiresAt == null ? null : reservationExpiresAt.toInstant(),
                            rs.getString("association_name"),
                            rs.getObject("dispute_reservation_id", UUID.class),
                            rs.getString("dispute_association_name"),
                            rs.getString("dispute_reason"));
                })
                .list();
    }

    public long countByDonor(UUID donorId) {
        return jdbc.sql("SELECT count(*) FROM donations WHERE donor_id = :donor")
                .param("donor", donorId)
                .query((rs, rowNum) -> rs.getLong(1))
                .single();
    }

    private static List<String> toList(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }
}
