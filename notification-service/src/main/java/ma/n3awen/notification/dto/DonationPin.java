package ma.n3awen.notification.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Message diffusé sur /topic/donations à toutes les associations connectées : un don vient d'apparaître
 * (ou de changer de statut). Aucune donnée personnelle : pas de titre, pas de donateur.
 */
public record DonationPin(UUID donationId, String status, double lat, double lng, Instant expireAt) {
}
