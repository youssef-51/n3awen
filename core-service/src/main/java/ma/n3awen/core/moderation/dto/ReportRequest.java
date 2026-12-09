package ma.n3awen.core.moderation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps de POST /api/donations/{id}/reports : un motif de la liste {@code ReportReason} et un commentaire libre. */
public record ReportRequest(@NotBlank @Size(max = 50) String reason, @Size(max = 1000) String comment) {
}
