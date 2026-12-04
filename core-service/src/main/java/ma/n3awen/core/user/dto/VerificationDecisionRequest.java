package ma.n3awen.core.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.n3awen.core.user.model.VerificationDecision;

/** Le motif est obligatoire pour REJECTED et MORE_INFO. */
public record VerificationDecisionRequest(@NotNull VerificationDecision decision, @Size(max = 1000) String reason) {
}
