package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.MyReservationResponse;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.MyReservationsRepository;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** « Mes collectes » : l'historique des réservations de l'association connectée (US-14). */
@Service
@RequiredArgsConstructor
public class MyReservationsService {

    static final int MAX_SIZE = 50;

    private final MyReservationsRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<MyReservationResponse> list(UUID associationId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "page >= 0 et size entre 1 et " + MAX_SIZE);
        }
        var content = repository.findByAssociation(associationId, size, page * size).stream()
                // Délai écoulé mais pas encore libérée par le job : l'association ne peut plus collecter, on l'affiche libérée.
                .map(r -> r.status() == ReservationStatus.ACTIVE && !r.expiresAt().isAfter(clock.instant())
                        ? r.withStatus(ReservationStatus.RELEASED) : r)
                .map(r -> r.withCanDispute(r.status() == ReservationStatus.RELEASED && r.disputeStatus() == null
                        && !clock.instant().isAfter(r.expiresAt().plus(ReservationDisputeService.WINDOW))))
                .toList();
        long total = repository.countByAssociation(associationId);
        return new PageResponse<>(content, page, size, total, (int) Math.ceil((double) total / size));
    }
}
