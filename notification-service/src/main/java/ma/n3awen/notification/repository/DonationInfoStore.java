package ma.n3awen.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Titre des dons connus de ce service (table donation_info), pour rédiger les notifications de cycle de vie. */
@Repository
@RequiredArgsConstructor
public class DonationInfoStore {

    private final JdbcClient jdbc;

    /** Enregistre le titre du don ; sans effet s'il est déjà connu (l'événement peut arriver deux fois). */
    public void save(UUID donationId, String title) {
        jdbc.sql("INSERT INTO donation_info (donation_id, title) VALUES (:id, :title) "
                        + "ON CONFLICT (donation_id) DO NOTHING")
                .param("id", donationId)
                .param("title", title)
                .update();
    }

    /** Vide si le don est antérieur à ce service (créé avant le déploiement) : la notification reste lisible. */
    public Optional<String> titleOf(UUID donationId) {
        return jdbc.sql("SELECT title FROM donation_info WHERE donation_id = :id")
                .param("id", donationId)
                .query(String.class)
                .optional();
    }

    public int deleteCreatedBefore(Instant limit) {
        return jdbc.sql("DELETE FROM donation_info WHERE created_at < :limit")
                .param("limit", Timestamp.from(limit))
                .update();
    }
}
