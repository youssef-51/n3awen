package ma.n3awen.core.moderation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.n3awen.core.moderation.model.ReportDecision;

/** Le motif est facultatif ; quand il est donné, il va au journal d'administration. */
public record ReportDecisionRequest(@NotNull ReportDecision decision, @Size(max = 1000) String reason) {
}
