package ma.n3awen.core.shared.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Contenus (champ data) des événements liés aux dons.
 * Règle : ajouter un champ ne change pas la version ; supprimer ou renommer un champ crée une version 2.
 * Aucun email ni téléphone dans les événements.
 */
public final class DonationEvents {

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

    /** Association à prévenir et sa distance au don en mètres (pour « Nouveau don à 800 m »). */
    public record RecipientDistance(UUID associationId, int distanceM) {
    }

    public record DonationReserved(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            Instant expiresAt) {
    }

    public record DonationReleased(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            int noShowCount) {
    }

    public record DonationCollected(
            UUID donationId,
            UUID reservationId,
            UUID donorId,
            UUID associationId,
            BigDecimal weightKg,
            int pointsDonor,
            int pointsAssociation) {
    }

    public record DonationExpired(
            UUID donationId,
            UUID donorId) {
    }

    /**
     * Annulation. {@code reservationId} est renseigné quand seule la RÉSERVATION est annulée (le don redevient
     * disponible, N3W-23) ; il est absent quand c'est le don lui-même qui est annulé (N3W-20).
     */
    public record DonationCancelled(
            UUID donationId,
            UUID donorId,
            UUID associationId,
            String cancelledBy,
            UUID reservationId) {
    }

    /**
     * Rayon élargi (US-24) : seules les associations situées entre l'ancien et le nouveau rayon sont à prévenir
     * (recipientIds, recipients avec leur distance). Les autres champs (titre, type, poids, heure limite, position)
     * ont été ajoutés sans changer la version : un lecteur plus ancien les ignore.
     */
    public record DonationWidened(
            UUID donationId,
            int radiusKm,
            List<UUID> recipientIds,
            String title,
            String type,
            BigDecimal weightKg,
            Instant expireAt,
            double lat,
            double lng,
            List<RecipientDistance> recipients) {
    }

    private DonationEvents() {
    }
}
