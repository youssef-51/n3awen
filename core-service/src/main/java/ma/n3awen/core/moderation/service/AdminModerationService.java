package ma.n3awen.core.moderation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.dto.AdminReportResponse;
import ma.n3awen.core.moderation.model.ReportDecision;
import ma.n3awen.core.moderation.model.ReportStatus;
import ma.n3awen.core.moderation.repository.AdminReportRepository;
import ma.n3awen.core.moderation.repository.AdminReportRepository.ResolvedReport;
import ma.n3awen.core.moderation.repository.DonationModerationRepository;
import ma.n3awen.core.moderation.repository.DonationModerationRepository.ModeratedDonation;
import ma.n3awen.core.moderation.repository.ReportRepository;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.DonationEvents.DonationCancelled;
import ma.n3awen.core.shared.event.DonationEvents.DonationCreated;
import ma.n3awen.core.shared.event.ModerationEvents.DonationModerated;
import ma.n3awen.core.shared.event.ModerationEvents.ReportDecided;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.UserType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-28 (N3W-38) : l'admin traite les signalements (diagramme 07).
 *
 * <p>Décider d'un signalement (accepter, rejeter) ne touche pas au don, sauf un cas : le rejet d'un signalement
 * d'association qui fait repasser un don masqué sous le seuil de masquage (3 signalements en attente) le rétablit.
 * Masquer, supprimer ou rétablir un don est une action à part, qui clôt en même temps les signalements en attente :
 * masquer ou supprimer les accepte, rétablir les rejette (ils ne comptent plus pour le seuil de masquage
 * automatique). Chaque action va au journal d'administration. Le donateur est prévenu de ce qui arrive à son don,
 * et chaque personne qui a signalé de la décision prise sur son signalement.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminModerationService {

    static final int MAX_PAGE_SIZE = 50;

    private final AdminReportRepository reports;
    private final ReportRepository openReports;
    private final DonationModerationRepository donations;
    private final OutboxService outbox;
    private final AdminActionLog adminLog;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AdminReportResponse> list(ReportStatus status, int page, int size) {
        ReportStatus filter = status == null ? ReportStatus.OPEN : status;
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        long total = reports.count(filter);
        List<AdminReportResponse> content = reports.search(filter, pageSize, (long) pageIndex * pageSize);
        return new PageResponse<>(content, pageIndex, pageSize, total, (int) Math.ceil(total / (double) pageSize));
    }

    @Transactional
    public void decide(UUID adminId, UUID reportId, ReportDecision decision, String reason) {
        var report = reports.lockReport(reportId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
        if (report.status() != ReportStatus.OPEN) {
            throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, "Ce signalement est déjà traité");
        }
        reports.setStatus(reportId, decision.status());
        adminLog.record(adminId, "REPORT_" + decision.name(), "REPORT", reportId, clean(reason));
        publishDecided(reportId, report.donationId(), report.donationTitle(), report.reporterId(), decision.name());

        // Un signalement d'association écarté peut faire repasser le don masqué sous le seuil : il revient alors.
        if (decision == ReportDecision.REJECTED && report.reporterType() == UserType.ASSOCIATION) {
            Instant now = clock.instant();
            donations.lock(report.donationId())
                    .filter(d -> d.status() == DonationStatus.HIDDEN)
                    .filter(d -> openReports.countOpenByAssociations(report.donationId()) < ReportService.HIDE_THRESHOLD)
                    .ifPresent(d -> {
                        restore(report.donationId(), d, now);
                        adminLog.record(adminId, "DONATION_RESTORED", "DONATION", report.donationId(),
                                "Rétabli automatiquement : moins de " + ReportService.HIDE_THRESHOLD
                                        + " signalements en attente");
                    });
        }
    }

    /** Masque, supprime ou rétablit un don. {@code hidden=false} rétablit ; {@code delete=true} supprime. */
    @Transactional
    public void changeVisibility(UUID adminId, UUID donationId, boolean hidden, boolean delete, String reason) {
        if (delete && !hidden) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Supprimer un don demande hidden=true");
        }
        String cleanReason = clean(reason);
        if (hidden && cleanReason == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Le motif est obligatoire pour masquer ou supprimer");
        }
        Instant now = clock.instant();
        ModeratedDonation donation = donations.lock(donationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DONATION_NOT_FOUND));

        if (delete) {
            requireStatus(donation, DonationStatus.AVAILABLE, DonationStatus.HIDDEN);
            donations.setStatus(donationId, DonationStatus.CANCELLED, now);
            resolve(donationId, donation, ReportStatus.ACCEPTED);
            if (donation.status() == DonationStatus.AVAILABLE) {
                removePin(donationId, donation);
            }
            publishModerated(donationId, donation, "DELETED");
            adminLog.record(adminId, "DONATION_DELETED", "DONATION", donationId, cleanReason);
        } else if (hidden) {
            requireStatus(donation, DonationStatus.AVAILABLE);
            donations.setStatus(donationId, DonationStatus.HIDDEN, now);
            resolve(donationId, donation, ReportStatus.ACCEPTED);
            removePin(donationId, donation);
            publishModerated(donationId, donation, "HIDDEN");
            adminLog.record(adminId, "DONATION_HIDDEN", "DONATION", donationId, cleanReason);
        } else {
            requireStatus(donation, DonationStatus.HIDDEN);
            resolve(donationId, donation, ReportStatus.REJECTED);
            restore(donationId, donation, now);
            adminLog.record(adminId, "DONATION_RESTORED", "DONATION", donationId, cleanReason);
        }
        log.info("Don {} : modération par l'admin {}", donationId, adminId);
    }

    /** HIDDEN -> AVAILABLE (pin de retour, donateur prévenu) ou EXPIRED si l'heure limite est passée. */
    private void restore(UUID donationId, ModeratedDonation donation, Instant now) {
        // Un don dont l'heure limite est passée pendant qu'il était masqué ne revient pas sur la carte.
        boolean stillValid = donation.expireAt().isAfter(now);
        donations.setStatus(donationId, stillValid ? DonationStatus.AVAILABLE : DonationStatus.EXPIRED, now);
        if (stillValid) {
            restorePin(donationId, donation);
        }
        publishModerated(donationId, donation, "RESTORED");
    }

    /** Clôt les signalements en attente du don et prévient chacun de ceux qui avaient signalé. */
    private void resolve(UUID donationId, ModeratedDonation donation, ReportStatus status) {
        for (ResolvedReport r : reports.resolveOpenForDonation(donationId, status)) {
            publishDecided(r.id(), donationId, donation.title(), r.reporterId(), status.name());
        }
    }

    private static void requireStatus(ModeratedDonation donation, DonationStatus... allowed) {
        for (DonationStatus s : allowed) {
            if (donation.status() == s) {
                return;
            }
        }
        throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION,
                "Action impossible sur un don " + donation.status());
    }

    /** Même événement qu'une annulation sans réservation : les cartes retirent le pin, personne n'est notifié. */
    private void removePin(UUID donationId, ModeratedDonation donation) {
        outbox.publish(Topics.DONATION_CANCELLED, donationId,
                new DonationCancelled(donationId, donation.donorId(), null, "DONOR", null));
    }

    /** Un don créé sans destinataire : le pin revient sur les cartes, sans nouvelle notification de don. */
    private void restorePin(UUID donationId, ModeratedDonation donation) {
        outbox.publish(Topics.DONATION_CREATED, donationId, new DonationCreated(donationId, donation.donorId(),
                donation.title(), donation.type(), donation.weightKg(), donation.expireAt(), donation.lat(),
                donation.lng(), List.of(), List.of()));
    }

    /** Message au donateur (c'est un admin qui a décidé : inutile de prévenir les administrateurs). */
    private void publishModerated(UUID donationId, ModeratedDonation donation, String action) {
        outbox.publish(Topics.DONATION_MODERATED, donationId,
                new DonationModerated(donationId, donation.title(), donation.donorId(), action, "ADMIN", List.of()));
    }

    private void publishDecided(UUID reportId, UUID donationId, String donationTitle, UUID reporterId,
                                String decision) {
        outbox.publish(Topics.REPORT_DECIDED, donationId,
                new ReportDecided(reportId, donationId, donationTitle, reporterId, decision));
    }

    private static String clean(String reason) {
        return reason == null || reason.isBlank() ? null : reason.trim();
    }
}
