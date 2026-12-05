package ma.n3awen.notification.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Message diffusé sur /topic/donations à toutes les associations connectées : un don vient d'apparaître
 * (ou de changer de statut : RESERVED, AVAILABLE, COLLECTED, EXPIRED, CANCELLED). Aucune donnée personnelle : pas de
 * titre, pas de donateur. lat, lng et expireAt ne sont renseignés que pour un nouveau don : pour un changement de
 * statut le frontend relit la carte.
 */
public record DonationPin(UUID donationId, String status, Double lat, Double lng, Instant expireAt) {
}
