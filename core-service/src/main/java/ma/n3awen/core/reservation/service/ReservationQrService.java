package ma.n3awen.core.reservation.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.model.ReservationStatus;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository;
import ma.n3awen.core.reservation.repository.ReservationCollectRepository.Target;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * N3W-25 : QR code de collecte de l'association. Le code à 6 chiffres n'est visible qu'à la réservation (la base ne
 * garde que son hash) ; le QR, lui, se recalcule à chaque affichage, donc l'association le retrouve en rouvrant
 * « Ma réservation ».
 */
@Service
@RequiredArgsConstructor
public class ReservationQrService {

    private final ReservationCollectRepository repository;
    private final QrTokenService tokens;
    private final Clock clock;

    /**
     * PNG du QR de la réservation de l'association.
     *
     * @throws BusinessException RESERVATION_NOT_FOUND (404, aussi pour la réservation d'une autre association),
     *                           RESERVATION_NOT_ACTIVE ou RESERVATION_EXPIRED (409) : un QR n'existe que pour une
     *                           réservation ACTIVE et non expirée
     */
    @Transactional(readOnly = true)
    public byte[] png(UUID associationId, UUID reservationId) {
        Target reservation = repository.findForQr(reservationId)
                .filter(r -> r.associationId().equals(associationId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESERVATION_NOT_FOUND));
        if (reservation.status() != ReservationStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.RESERVATION_NOT_ACTIVE, "Cette réservation n'est plus active");
        }
        if (!reservation.expiresAt().isAfter(clock.instant())) {
            throw new BusinessException(ErrorCode.RESERVATION_EXPIRED, "Le délai de réservation est écoulé");
        }
        return QrImage.png(tokens.issue(reservation.id(), reservation.expiresAt(), reservation.pickupCodeHash()));
    }
}
