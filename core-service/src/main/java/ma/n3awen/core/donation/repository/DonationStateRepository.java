package ma.n3awen.core.donation.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationCollection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Changements de statut d'un don demandés par d'autres modules (réservation, ...). */
@Repository
@RequiredArgsConstructor
public class DonationStateRepository {

    private final JdbcClient jdbc;

    /**
     * Passe le don de AVAILABLE à RESERVED en une seule instruction (ADR-005) : de deux requêtes simultanées,
     * une seule modifie la ligne, l'autre en modifie 0. Un don dont l'heure limite est passée n'est pas réservable.
     *
     * @return l'identifiant du donateur si le don a été réservé, vide sinon
     */
    public Optional<UUID> markReserved(UUID donationId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'RESERVED', version = version + 1, updated_at = :now
                WHERE id = :id AND status = 'AVAILABLE' AND expire_at > :now
                RETURNING donor_id
                """)
                .param("id", donationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> rs.getObject("donor_id", UUID.class))
                .optional();
    }

    /**
     * Remet le don à AVAILABLE quand sa réservation est libérée : RESERVED -> AVAILABLE, atomiquement.
     * Un don dans un autre statut (annulé, masqué, collecté...) n'est pas touché.
     *
     * @return l'identifiant du donateur si le don est redevenu disponible, vide sinon
     */
    public Optional<UUID> markAvailable(UUID donationId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'AVAILABLE', version = version + 1, updated_at = :now
                WHERE id = :id AND status = 'RESERVED'
                RETURNING donor_id
                """)
                .param("id", donationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> rs.getObject("donor_id", UUID.class))
                .optional();
    }

    /**
     * Marque le don comme collecté : RESERVED -> COLLECTED, atomiquement. Un don dans un autre statut
     * (annulé, masqué...) n'est pas touché.
     *
     * @return le donateur et le poids pour l'événement donation.collected, vide si le statut n'était pas RESERVED
     */
    public Optional<DonationCollection> markCollected(UUID donationId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'COLLECTED', version = version + 1, updated_at = :now
                WHERE id = :id AND status = 'RESERVED'
                RETURNING donor_id, weight_kg
                """)
                .param("id", donationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((rs, rowNum) -> new DonationCollection(
                        rs.getObject("donor_id", UUID.class), rs.getBigDecimal("weight_kg")))
                .optional();
    }

    /**
     * Réclamation acceptée (N3W-51) : le don a bien été collecté par l'association qui l'avait réservé, même si
     * la réservation avait été libérée et le don remis en ligne (AVAILABLE) ou expiré depuis.
     *
     * @return false si le don est dans un autre statut (annulé, masqué, ou déjà repris par quelqu'un d'autre)
     */
    public boolean markCollectedAfterDispute(UUID donationId, Instant now) {
        return jdbc.sql("""
                UPDATE donations
                SET status = 'COLLECTED', version = version + 1, updated_at = :now
                WHERE id = :id AND status IN ('AVAILABLE', 'EXPIRED')
                """)
                .param("id", donationId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() == 1;
    }

    public boolean exists(UUID donationId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM donations WHERE id = :id)")
                .param("id", donationId)
                .query((rs, rowNum) -> rs.getBoolean(1))
                .single();
    }
}
