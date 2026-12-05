package ma.n3awen.core.reservation.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.dto.ReservationResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationRepository;
import ma.n3awen.core.reservation.repository.ReservationRepository.Row;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationReserved;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-15 (N3W-22) : réserver un don (ADR-005).
 * Tout se passe dans une seule transaction : statut du don, réservation et événement donation.reserved (outbox).
 */
@Service
@RequiredArgsConstructor
public class ReservationService {

    /** created = false quand la même Idempotency-Key est rejouée (le contrôleur répond alors 200 au lieu de 201). */
    public record Result(ReservationResponse reservation, boolean created) {
    }

    private final UserService userService;
    private final DonationStateService donationState;
    private final ReservationRepository repository;
    private final OutboxService outbox;
    private final PasswordEncoder passwordEncoder;
    private final N3awenProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public Result reserve(UUID associationId, UUID donationId, UUID idempotencyKey) {
        Instant now = clock.instant();

        userService.requireCanReserve(associationId, now);        // ACTIVE et non bloquée, sinon 403
        repository.lockAssociation(associationId);                // une réservation à la fois par association

        var replay = repository.findByIdempotencyKey(idempotencyKey);
        if (replay.isPresent()) {
            Row existing = replay.get();
            if (!existing.associationId().equals(associationId) || !existing.donationId().equals(donationId)) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                        "Cette Idempotency-Key a déjà servi pour une autre réservation");
            }
            return new Result(toResponse(existing, null), false);
        }

        int max = properties.reservation().maxActivePerAssociation();
        if (repository.countActive(associationId, now) >= max) {
            throw new BusinessException(ErrorCode.TOO_MANY_ACTIVE_RESERVATIONS,
                    max + " réservations actives au maximum");
        }

        UUID donorId = donationState.reserve(donationId, now);    // 404 si inconnu, 409 si pas AVAILABLE

        UUID id = UUID.randomUUID();
        Instant expiresAt = now.plus(properties.reservation().ttl());
        String pickupCode = generatePickupCode();
        repository.insert(id, donationId, associationId, idempotencyKey, passwordEncoder.encode(pickupCode),
                now, expiresAt);

        outbox.publish(Topics.DONATION_RESERVED, donationId,
                new DonationReserved(donationId, id, donorId, associationId, expiresAt));

        return new Result(new ReservationResponse(id, donationId, ReservationStatus.ACTIVE, now, expiresAt,
                pickupCode), true);
    }

    /** « Ma réservation » : visible uniquement par l'association qui l'a faite (404 pour les autres). */
    @Transactional(readOnly = true)
    public ReservationResponse get(UUID associationId, UUID reservationId) {
        Row row = repository.findById(reservationId)
                .filter(r -> r.associationId().equals(associationId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));
        return toResponse(row, null);
    }

    /** Code à 6 chiffres tiré avec un générateur cryptographique, zéros initiaux conservés. */
    String generatePickupCode() {
        return String.format("%06d", random.nextInt(1_000_000));
    }

    private static ReservationResponse toResponse(Row row, String pickupCode) {
        return new ReservationResponse(row.id(), row.donationId(), row.status(), row.reservedAt(), row.expiresAt(),
                pickupCode);
    }
}
