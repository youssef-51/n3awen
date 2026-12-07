package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.service.DonationStateService;
import ma.n3awen.core.gamification.service.PointsService;
import ma.n3awen.core.reservation.dto.PendingDisputeResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationDisputeRepository;
import ma.n3awen.core.reservation.repository.ReservationDisputeRepository.Target;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.ReservationEvents.DisputeResolved;
import ma.n3awen.core.shared.event.ReservationEvents.ReservationDisputed;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.service.UserBlockService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * N3W-51 (CDC 6.8, diagrammes 05 et 08) : « j'étais sur place ».
 * L'association conteste une non-collecte sous 24 h ; le donateur confirme ou refuse, ou un administrateur tranche.
 * Si la réclamation est acceptée : réservation RELEASED -> COLLECTED et, si une pénalité avait été appliquée pour
 * cette non-collecte, ligne PENALTY_CANCELLED (+20) et fin du blocage. La ligne de pénalité d'origine n'est jamais
 * supprimée. Si elle est refusée, la non-collecte est maintenue. Tout est écrit dans une seule transaction
 * avec l'événement (outbox).
 */
@Service
@RequiredArgsConstructor
public class ReservationDisputeService {

    /** Délai pour contester, compté depuis l'heure limite de la réservation (CDC 6.8). */
    static final Duration WINDOW = Duration.ofHours(24);
    static final int MAX_SIZE = 50;

    private static final String BY_DONOR = "DONOR";
    private static final String BY_ADMIN = "ADMIN";

    private final ReservationDisputeRepository repository;
    private final DonationStateService donationState;
    private final PointsService points;
    private final UserBlockService userBlocks;
    private final AdminActionLog adminLog;
    private final OutboxService outbox;
    private final Clock clock;

    /** L'association conteste. 404 si la réservation n'est pas la sienne ; 409 dans les autres cas refusés. */
    @Transactional
    public void open(UUID associationId, UUID reservationId, String reason) {
        Target target = repository.findForUpdate(reservationId)
                .filter(t -> t.associationId().equals(associationId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));
        Instant now = clock.instant();
        if (target.disputeStatus() != null) {
            throw new BusinessException(ErrorCode.DISPUTE_ALREADY_FILED, "Une réclamation a déjà été déposée");
        }
        if (target.status() != ReservationStatus.RELEASED) {
            throw new BusinessException(ErrorCode.DISPUTE_NOT_ALLOWED,
                    "Seule une réservation non collectée (libérée) peut être contestée");
        }
        if (now.isAfter(target.expiresAt().plus(WINDOW))) {
            throw new BusinessException(ErrorCode.DISPUTE_WINDOW_CLOSED,
                    "Le délai de 24 h pour contester est écoulé");
        }
        String cleaned = reason == null || reason.isBlank() ? null : reason.strip();
        repository.markDisputed(reservationId, cleaned, now);
        outbox.publish(Topics.RESERVATION_DISPUTED, target.donationId(), new ReservationDisputed(reservationId,
                target.donationId(), target.donationTitle(), target.donorId(), associationId,
                target.associationName()));
    }

    /** Le donateur du don répond : confirme (réclamation acceptée) ou refuse (non-collecte maintenue). */
    @Transactional
    public void respond(UUID donorId, UUID reservationId, boolean confirm) {
        Target target = repository.findForUpdate(reservationId)
                .filter(t -> t.donorId().equals(donorId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));
        decide(target, confirm, BY_DONOR);
    }

    /** Un administrateur tranche ; la décision est inscrite au journal d'administration. */
    @Transactional
    public void resolveByAdmin(UUID adminId, UUID reservationId, boolean accept) {
        Target target = repository.findForUpdate(reservationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));
        decide(target, accept, BY_ADMIN);
        adminLog.record(adminId, accept ? "ACCEPT_DISPUTE" : "REJECT_DISPUTE", "RESERVATION", reservationId, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<PendingDisputeResponse> listPending(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "page >= 0 et size entre 1 et " + MAX_SIZE);
        }
        long total = repository.countPending();
        return new PageResponse<>(repository.listPending(size, page * size), page, size, total,
                (int) Math.ceil((double) total / size));
    }

    private void decide(Target target, boolean accept, String decidedBy) {
        if (!"PENDING".equals(target.disputeStatus())) {
            throw new BusinessException(ErrorCode.NO_PENDING_DISPUTE, "Aucune réclamation en attente");
        }
        Instant now = clock.instant();
        boolean penaltyCancelled = false;
        if (accept) {
            // Don remis en ligne ou expiré depuis : il redevient « collecté ». Déjà repris par un autre : on refuse.
            if (!donationState.collectAfterDispute(target.donationId(), now)) {
                throw new BusinessException(ErrorCode.DISPUTE_DONATION_TAKEN,
                        "Le don a été réservé ou collecté par quelqu'un d'autre, ou n'est plus disponible");
            }
            repository.markAccepted(target.id(), decidedBy, now);
            var cancelled = points.cancelPenalty(target.associationId(), target.donationId(), target.expiresAt(),
                    now);
            if (cancelled.isPresent()) {
                penaltyCancelled = true;
                // Seule la pénalité la plus récente porte le blocage en cours ; une plus ancienne n'a plus d'effet.
                if (cancelled.get().wasLatest()) {
                    userBlocks.liftBlockIfAny(target.associationId(), now);
                }
            }
        } else {
            repository.markRejected(target.id(), decidedBy, now);
        }
        outbox.publish(Topics.RESERVATION_DISPUTE_RESOLVED, target.donationId(), new DisputeResolved(target.id(),
                target.donationId(), target.donationTitle(), target.donorId(), target.associationId(),
                accept ? "ACCEPTED" : "REJECTED", decidedBy, penaltyCancelled));
    }
}
