package ma.n3awen.core.moderation.service;

import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.dto.ReportRequest;
import ma.n3awen.core.moderation.model.ReportReason;
import ma.n3awen.core.moderation.repository.ReportRepository;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.ModerationEvents.DonationModerated;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.service.UserBlockService;
import ma.n3awen.core.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-28 (N3W-37) : signaler un don. Un signalement par compte et par don ; quand 3 associations différentes ont
 * signalé le même don, il est masqué (HIDDEN) jusqu'à la décision de l'admin (diagramme 07, N3W-38).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    /** Nombre de comptes d'association distincts qui masquent un don. */
    static final int HIDE_THRESHOLD = 3;

    private final ReportRepository reports;
    private final UserService userService;
    private final UserBlockService userBlocks;
    private final OutboxService outbox;
    private final Clock clock;

    @Transactional
    public void report(UUID reporterId, UserType role, UUID donationId, ReportRequest request) {
        if (role == UserType.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Un administrateur traite les signalements, il n'en fait pas");
        }
        if (role == UserType.ASSOCIATION) {
            userService.requireActiveAssociation(reporterId);
        }
        ReportReason reason = parse(request.reason());
        if (!reason.allowedFor(role)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Ce motif n'est pas proposé à votre type de compte");
        }

        var donation = reports.lockDonation(donationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DONATION_NOT_FOUND));
        boolean reportable = switch (role) {
            // Un donateur ne signale que sur ses propres dons ; une association, que sur ce qu'elle peut voir.
            case DONOR -> donation.donorId().equals(reporterId);
            case ASSOCIATION -> donation.status() != DonationStatus.HIDDEN && donation.status() != DonationStatus.CANCELLED;
            case ADMIN -> false;
        };
        if (!reportable) {
            throw new BusinessException(ErrorCode.DONATION_NOT_FOUND);
        }

        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().trim();
        var now = clock.instant();
        if (!reports.insert(UUID.randomUUID(), donationId, reporterId, reason.name(), comment, now)) {
            throw new BusinessException(ErrorCode.REPORT_ALREADY_FILED);
        }

        // Seules les associations font masquer un don : le signalement d'un donateur vise l'association, pas son don.
        if (role == UserType.ASSOCIATION && reports.countOpenByAssociations(donationId) >= HIDE_THRESHOLD
                && reports.hideIfAvailable(donationId, now)) {
            // Même événement qu'une annulation sans réservation : les cartes retirent le pin, personne n'est notifié.
            outbox.publish(Topics.DONATION_CANCELLED, donationId,
                    new DonationCancelled(donationId, donation.donorId(), null, "DONOR", null));
            // Le donateur apprend que son don est masqué ; les administrateurs, qu'il y a un don à examiner.
            outbox.publish(Topics.DONATION_MODERATED, donationId, new DonationModerated(donationId, donation.title(),
                    donation.donorId(), "HIDDEN", "SYSTEM", userBlocks.activeAdminIds()));
            log.info("Don {} masqué : {} associations l'ont signalé", donationId, HIDE_THRESHOLD);
        }
    }

    private static ReportReason parse(String value) {
        try {
            return ReportReason.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Motif de signalement inconnu");
        }
    }
}
