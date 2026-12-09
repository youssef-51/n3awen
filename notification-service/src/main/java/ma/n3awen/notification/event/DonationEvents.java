package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * COPIE CÔTÉ CONSOMMATEUR du contrat décrit dans docs/events/.
 * @JsonIgnoreProperties(ignoreUnknown = true) : un champ ajouté par core-service ne casse pas la lecture.
 * Contenus (champ data) des événements liés aux dons.
 * Règle : ajouter un champ ne change pas la version ; supprimer ou renommer un champ crée une version 2.
 * Aucun email ni téléphone dans les événements.
 */
public final class DonationEvents {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationCreated(
            UUID donationId,
            UUID donorId,
            String title,
            String type,
            BigDecimal weightKg,
            Instant expireAt,
            double lat,
            double lng,
            List<UUID> recipientIds,
            List<RecipientDistance> recipients) {
    }

    /** Association à prévenir et sa distance au don en mètres (ajouté sans changer la version du contrat). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RecipientDistance(UUID associationId, int distanceM) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationReserved(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            Instant expiresAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationReleased(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            int noShowCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationCollected(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            BigDecimal weightKg,
            int pointsDonor,
            int pointsAssociation) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationExpired(
            UUID donationId,
            UUID donorId) {
    }

    /** reservationId renseigné : seule la réservation est annulée et le don redevient disponible (N3W-23). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationCancelled(
            UUID donationId,
            UUID donorId,
            UUID associationId,
            String cancelledBy,
            UUID reservationId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DonationWidened(
            UUID donationId,
            int radiusKm,
            List<UUID> recipientIds,
            String title,
            String type,
            BigDecimal weightKg,
            Instant expireAt,
            Double lat,
            Double lng,
            List<RecipientDistance> recipients) {
    }

    private DonationEvents() {
    }
}
