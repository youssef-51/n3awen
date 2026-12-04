package ma.n3awen.core.donation.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.dto.DonationSearchCriteria;
import ma.n3awen.core.donation.repository.DonationSearchRepository;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-10 (N3W-19) : liste et carte des dons proches, réservées aux associations vérifiées. */
@Service
public class DonationSearchService {

    static final int MAX_RADIUS_KM = 50;
    static final int MAX_PAGE_SIZE = 50;
    static final Duration URGENT_WINDOW = Duration.ofHours(1);

    private final UserService userService;
    private final DonationSearchRepository repository;
    private final Clock clock;
    private final Timer searchTimer;

    public DonationSearchService(UserService userService, DonationSearchRepository repository, Clock clock,
                                 MeterRegistry meters) {
        this.userService = userService;
        this.repository = repository;
        this.clock = clock;
        // Visible dans /actuator/metrics/n3awen.donations.search (objectif CDC : p95 < 200 ms)
        this.searchTimer = Timer.builder("n3awen.donations.search")
                .description("Durée de la recherche de dons proches")
                .publishPercentileHistogram()
                .register(meters);
    }

    @Transactional(readOnly = true)
    public PageResponse<DonationDetailResponse> search(UUID associationId, DonationSearchCriteria c) {
        userService.requireActiveAssociation(associationId); // 403 si l'association n'est pas ACTIVE
        validate(c);

        return searchTimer.record(() -> {
            Instant now = clock.instant();
            Instant urgentBefore = c.urgent() ? now.plus(URGENT_WINDOW) : null;
            List<DonationDetailResponse> content = repository.search(c, now, urgentBefore);
            long total = repository.count(c, now, urgentBefore);
            int totalPages = (int) Math.ceil(total / (double) c.size());
            return new PageResponse<>(content, c.page(), c.size(), total, totalPages);
        });
    }

    private static void validate(DonationSearchCriteria c) {
        if (c.lat() < -90 || c.lat() > 90 || c.lng() < -180 || c.lng() > 180) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Position invalide");
        }
        if (c.radiusKm() < 1 || c.radiusKm() > MAX_RADIUS_KM) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "radiusKm doit être compris entre 1 et " + MAX_RADIUS_KM);
        }
        if (c.page() < 0 || c.size() < 1 || c.size() > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page >= 0 et size entre 1 et " + MAX_PAGE_SIZE);
        }
        if (!"distance".equals(c.sort()) && !"expireAt".equals(c.sort())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "sort doit valoir distance ou expireAt");
        }
    }
}
