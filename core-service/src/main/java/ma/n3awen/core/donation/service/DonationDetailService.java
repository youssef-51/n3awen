package ma.n3awen.core.donation.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.repository.DonationDetailRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-11 (N3W-47) : détail d'un don.
 * <ul>
 *   <li>association : doit être ACTIVE (sinon 403), ne voit pas les dons masqués ;</li>
 *   <li>donateur : ne voit que ses propres dons (404 pour les autres, on ne révèle pas leur existence) ;</li>
 *   <li>admin : voit tout ;</li>
 *   <li>téléphone du donateur : uniquement pour l'association qui a réservé le don (voir le repository).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class DonationDetailService {

    private final UserService userService;
    private final DonationDetailRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public DonationDetailResponse get(UUID viewerId, UserType role, UUID donationId, Double lat, Double lng) {
        validatePosition(lat, lng);
        if (role == UserType.ASSOCIATION) {
            userService.requireActiveAssociation(viewerId); // 403 si l'association n'est pas ACTIVE
        }

        var found = repository.find(donationId, viewerId, lat, lng)
                .orElseThrow(() -> new BusinessException(ErrorCode.DONATION_NOT_FOUND));
        var donation = found.detail();

        boolean visible = switch (role) {
            case DONOR -> found.donorId().equals(viewerId);
            case ASSOCIATION -> donation.status() != DonationStatus.HIDDEN || donation.reservedByMe();
            case ADMIN -> true;
        };
        if (!visible) {
            throw new BusinessException(ErrorCode.DONATION_NOT_FOUND);
        }

        // Heure limite passée mais statut pas encore mis à jour par le job d'expiration : on n'affiche pas "disponible".
        if (donation.status() == DonationStatus.AVAILABLE && !donation.expireAt().isAfter(clock.instant())) {
            return donation.withStatus(DonationStatus.EXPIRED);
        }
        return donation;
    }

    /** lat et lng vont ensemble ; sans eux, la distance est calculée depuis l'adresse du compte. */
    private static void validatePosition(Double lat, Double lng) {
        if ((lat == null) != (lng == null)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "lat et lng vont ensemble");
        }
        if (lat != null && (lat < -90 || lat > 90 || lng < -180 || lng > 180)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Position invalide");
        }
    }
}
