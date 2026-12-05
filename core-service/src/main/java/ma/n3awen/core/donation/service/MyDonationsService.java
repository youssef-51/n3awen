package ma.n3awen.core.donation.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.MyDonationResponse;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.repository.MyDonationsRepository;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** « Mes dons » du donateur connecté (première version de US-14 ; l'historique filtré vient avec N3W-41). */
@Service
@RequiredArgsConstructor
public class MyDonationsService {

    static final int MAX_SIZE = 50;

    private final MyDonationsRepository repository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<MyDonationResponse> list(UUID donorId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "page >= 0 et size entre 1 et " + MAX_SIZE);
        }
        var content = repository.findByDonor(donorId, size, page * size).stream()
                // Heure limite passée mais statut pas encore mis à jour par le job d'expiration : pas "disponible".
                .map(d -> d.status() == DonationStatus.AVAILABLE && !d.expireAt().isAfter(clock.instant())
                        ? d.withStatus(DonationStatus.EXPIRED) : d)
                .toList();
        long total = repository.countByDonor(donorId);
        return new PageResponse<>(content, page, size, total, (int) Math.ceil((double) total / size));
    }
}
