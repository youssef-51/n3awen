package ma.n3awen.core.donation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.model.Allergens;
import ma.n3awen.core.donation.dto.CreateDonationRequest;
import ma.n3awen.core.donation.dto.DonationResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.donation.repository.DonationRepository;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationCreated;
import ma.n3awen.core.shared.event.DonationEvents.RecipientDistance;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.GeoPoint;
import ma.n3awen.core.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-07 (N3W-17) : création d'un don. */
@Service
@RequiredArgsConstructor
public class DonationService {

    static final int MAX_CREATIONS_PER_HOUR = 10;
    static final BigDecimal DEFAULT_KG_PER_UNIT = new BigDecimal("0.5");

    private final DonationRepository donations;
    private final UserService userService;
    private final MatchingService matching;
    private final OutboxService outbox;
    private final N3awenProperties props;
    private final Clock clock;

    @Transactional
    public DonationResponse create(UUID donorId, CreateDonationRequest req) {
        Instant now = clock.instant();
        PhotoKeys.requireOwned(donorId, req.photoKey());

        GeoPoint position = userService.requireActiveDonorLocation(donorId);

        if (donations.countByDonorIdAndCreatedAtAfter(donorId, now.minus(Duration.ofHours(1))) >= MAX_CREATIONS_PER_HOUR) {
            throw new BusinessException(ErrorCode.DONATION_RATE_LIMIT,
                    "Limite de " + MAX_CREATIONS_PER_HOUR + " dons par heure atteinte");
        }

        UUID id = UUID.randomUUID();
        DonationType type = req.type() == null ? DonationType.AUTRE : req.type();
        BigDecimal weight = req.weightKg() != null
                ? req.weightKg()
                : DEFAULT_KG_PER_UNIT.multiply(BigDecimal.valueOf(req.quantity()));
        int radiusKm = props.matching().defaultRadiusKm();

        donations.insert(id, donorId, req.title().trim(), req.description(), type.name(), req.quantity(),
                weight, req.storage() == null ? null : req.storage().name(), toPgArray(Allergens.normalize(req.allergens())),
                req.photoKey(), position.lat(), position.lng(), req.expireAt(), radiusKm, now);

        // Associations ACTIVE à moins de radiusKm, de la plus proche à la plus éloignée (module matching).
        List<Recipient> recipients = matching.findRecipients(position, radiusKm);
        outbox.publish(Topics.DONATION_CREATED, id, new DonationCreated(
                id, donorId, req.title().trim(), type.name(), weight, req.expireAt(),
                position.lat(), position.lng(),
                recipients.stream().map(Recipient::associationId).toList(),
                recipients.stream().map(r -> new RecipientDistance(r.associationId(), r.distanceMeters())).toList()));

        return new DonationResponse(id, req.title().trim(), type.name(), req.quantity(), weight,
                req.expireAt(), DonationStatus.AVAILABLE.name(), now);
    }

    /** Littéral de tableau Postgres. Les valeurs sont déjà limitées à [A-Za-z0-9_] par la validation du DTO. */
    private static String toPgArray(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return "{" + String.join(",", values) + "}";
    }
}
