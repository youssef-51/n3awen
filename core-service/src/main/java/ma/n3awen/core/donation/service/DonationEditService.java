package ma.n3awen.core.donation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.Allergens;
import ma.n3awen.core.donation.dto.DonationResponse;
import ma.n3awen.core.donation.dto.UpdateDonationRequest;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.repository.DonationEditRepository;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-12 : le donateur modifie ou annule son don (diagramme 07), seulement tant qu'il est AVAILABLE.
 * Un don RESERVED doit d'abord voir sa réservation annulée. Un don qui n'est pas à ce donateur
 * est traité comme introuvable (404) : on ne révèle pas l'existence des dons des autres.
 */
@Service
@RequiredArgsConstructor
public class DonationEditService {

    private final DonationEditRepository donations;
    private final OutboxService outbox;
    private final Clock clock;

    @Transactional
    public DonationResponse update(UUID donorId, UUID donationId, UpdateDonationRequest req) {
        Instant now = clock.instant();
        PhotoKeys.requireOwned(donorId, req.photoKey());
        return donations.update(donationId, donorId, req.title().trim(), req.quantity(), req.expireAt(),
                        req.type() == null ? null : req.type().name(), req.weightKg(), req.description(),
                        req.storage() == null ? null : req.storage().name(), toPgArrayForUpdate(Allergens.normalize(req.allergens())),
                        req.photoKey(), now)
                .orElseThrow(() -> notEditable(donorId, donationId));
    }

    /** AVAILABLE -> CANCELLED, puis donation.cancelled (aucune réservation à prévenir : le don est disponible). */
    @Transactional
    public void cancel(UUID donorId, UUID donationId) {
        if (!donations.cancel(donationId, donorId, clock.instant())) {
            throw notEditable(donorId, donationId);
        }
        outbox.publish(Topics.DONATION_CANCELLED, donationId,
                new DonationCancelled(donationId, donorId, null, "DONOR", null));
    }

    /** Explique pourquoi rien n'a changé : introuvable (ou d'un autre donateur), réservé, ou plus modifiable. */
    private BusinessException notEditable(UUID donorId, UUID donationId) {
        var found = donations.findOwnerAndStatus(donationId).filter(d -> d.donorId().equals(donorId));
        if (found.isEmpty()) {
            return new BusinessException(ErrorCode.DONATION_NOT_FOUND, "Don introuvable");
        }
        String status = found.get().status();
        if (DonationStatus.RESERVED.name().equals(status)) {
            return new BusinessException(ErrorCode.DONATION_NOT_EDITABLE,
                    "Don réservé : annulez d'abord la réservation");
        }
        if (DonationStatus.AVAILABLE.name().equals(status)) {   // statut AVAILABLE mais heure limite dépassée
            return new BusinessException(ErrorCode.DONATION_NOT_EDITABLE, "Don expiré : plus modifiable");
        }
        return new BusinessException(ErrorCode.DONATION_NOT_EDITABLE, "Don non modifiable (statut " + status + ")");
    }

    /**
     * Littéral de tableau Postgres ; valeurs limitées à [A-Za-z0-9_] par la validation du DTO.
     * Liste absente : null, le don garde ses allergènes. Liste vide : « {} », le donateur les a tous retirés.
     */
    private static String toPgArrayForUpdate(List<String> values) {
        return values == null ? null : "{" + String.join(",", values) + "}";
    }
}
