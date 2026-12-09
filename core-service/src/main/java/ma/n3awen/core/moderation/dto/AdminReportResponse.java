package ma.n3awen.core.moderation.dto;

import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.moderation.model.ReportStatus;
import ma.n3awen.core.user.model.UserType;

/** Une ligne de la file « Signalements » : le motif, qui signale, et l'état actuel du don signalé. */
public record AdminReportResponse(
        UUID id,
        UUID donationId,
        String donationTitle,
        DonationStatus donationStatus,
        UUID reporterId,
        String reporterName,
        UserType reporterType,
        String reason,
        String comment,
        ReportStatus status,
        Instant createdAt) {
}
