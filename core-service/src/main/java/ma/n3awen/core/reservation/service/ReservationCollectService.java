package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.reservation.dto.CollectResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository.Target;
import ma.n3awen.core.shared.event.DonationEvents.DonationCollected;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-18 (N3W-26) : le donateur saisit le code à 6 chiffres que l'association lui dicte, ou scanne son QR code
 * (US-19, N3W-25) : mêmes règles pour les deux, avec le même compteur de 5 essais.
 * Réservation COLLECTED, don COLLECTED, points crédités (US-25) et événement donation.collected (outbox)
 * dans une seule transaction.
 */
@Service
@RequiredArgsConstructor
public class ReservationCollectService {

    /** 5 codes faux de suite bloquent la validation pendant 5 minutes (CDC, US-18). */
    static final int MAX_FAILED_ATTEMPTS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    private final ReservationCollectRepository repository;
    private final DonationStateService donationState;
    private final PointsService points;
    private final PasswordEncoder passwordEncoder;
    private final QrTokenService qrTokens;
    private final OutboxService outbox;
    private final Clock clock;

    /**
     * noRollbackFor : un code faux doit enregistrer l'essai (et le blocage) AVANT de renvoyer l'erreur 422,
     * sinon le compteur serait annulé avec la transaction et le blocage ne se déclencherait jamais.
     * Ce n'est sûr que parce que toute BusinessException est levée avant la moindre écriture, sauf celle-là.
     * Si tu ajoutes une écriture avant un contrôle qui peut échouer, retire noRollbackFor et enregistre l'essai
     * dans une transaction séparée.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public CollectResponse collect(UUID donorId, UUID reservationId, String code) {
        return collect(donorId, reservationId, code, null);
    }

    /**
     * Collecte par code (code renseigné) ou par QR code (qrToken renseigné), jamais les deux ni aucun.
     * Un jeton falsifié ou venant d'une autre réservation est un essai raté comme un code faux : 422
     * INVALID_QR_TOKEN, puis blocage de 5 minutes au 5e de suite. Un jeton déjà utilisé trouve la réservation
     * COLLECTED : 409 RESERVATION_NOT_ACTIVE.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public CollectResponse collect(UUID donorId, UUID reservationId, String code, String qrToken) {
        boolean byQr = qrToken != null && !qrToken.isBlank();
        boolean byCode = code != null && !code.isBlank();
        if (byQr == byCode) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Renseignez le code ou le QR code, pas les deux");
        }
        Instant now = clock.instant();

        // Réservation d'un autre donateur : introuvable, on ne révèle pas son existence.
        Target reservation = repository.findForCollect(reservationId)
                .filter(r -> r.donorId().equals(donorId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));

        if (reservation.status() != ReservationStatus.ACTIVE) { // un code ne sert qu'une fois
            throw new BusinessException(ErrorCode.RESERVATION_NOT_ACTIVE, "Cette réservation n'est plus active");
        }
        if (!reservation.expiresAt().isAfter(now)) {
            throw new BusinessException(ErrorCode.RESERVATION_EXPIRED, "Le délai de réservation est écoulé");
        }
        if (reservation.lockedUntil() != null && reservation.lockedUntil().isAfter(now)) {
            throw new BusinessException(ErrorCode.PICKUP_CODE_LOCKED,
                    "Trop de codes faux, réessayez après " + reservation.lockedUntil(),
                    Map.of("lockedUntil", reservation.lockedUntil().toString()));
        }

        boolean valid = byQr
                ? qrTokens.verify(reservation.id(), reservation.expiresAt(), reservation.pickupCodeHash(), qrToken)
                : passwordEncoder.matches(code, reservation.pickupCodeHash());
        if (!valid) {
            throw failedAttempt(reservation, now, byQr ? ErrorCode.INVALID_QR_TOKEN : ErrorCode.INVALID_PICKUP_CODE);
        }

        // Le don d'abord : s'il n'est plus RESERVED (annulé, masqué), rien n'a encore été écrit.
        var collected = donationState.collect(reservation.donationId(), now)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_ACTIVE,
                        "Ce don n'est plus à collecter"));
        // La ligne est verrouillée et son état vient d'être vérifié : la mise à jour ne peut pas échouer.
        if (!repository.markCollected(reservation.id(), now)) {
            throw new IllegalStateException("Réservation " + reservation.id() + " modifiée pendant la collecte");
        }

        // Points dans la même transaction : si l'un des deux échoue, rien n'est collecté.
        var credited = points.creditCollection(collected.donorId(), reservation.associationId(),
                reservation.donationId(), collected.weightKg(), now);
        outbox.publish(Topics.DONATION_COLLECTED, reservation.donationId(),
                new DonationCollected(reservation.donationId(), reservation.id(), collected.donorId(),
                        reservation.associationId(), collected.weightKg(), credited.donor(), credited.association()));
        return new CollectResponse(reservation.id(), collected.weightKg(), credited.donor(), credited.association());
    }

    /** Enregistre le code ou le QR faux ; au 5e de suite, bloque 5 minutes et repart de zéro pour la fois suivante. */
    private BusinessException failedAttempt(Target reservation, Instant now, ErrorCode errorCode) {
        String what = errorCode == ErrorCode.INVALID_QR_TOKEN ? "QR code invalide" : "Code incorrect";
        int attempts = reservation.failedAttempts() + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            Instant lockedUntil = now.plus(LOCK_DURATION);
            repository.recordFailedAttempt(reservation.id(), 0, lockedUntil);
            return new BusinessException(errorCode,
                    what + ". Validation bloquée jusqu'à " + lockedUntil,
                    Map.of("attemptsLeft", 0, "lockedUntil", lockedUntil.toString()));
        }
        repository.recordFailedAttempt(reservation.id(), attempts, null);
        return new BusinessException(errorCode, what, Map.of("attemptsLeft", MAX_FAILED_ATTEMPTS - attempts));
    }
}
