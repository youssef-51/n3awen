package ma.n3awen.core.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.n3awen.core.user.model.AccountStatus;

/** Seuls ACTIVE (réactivation), SUSPENDED et BANNED sont acceptés ; le motif est obligatoire pour les deux derniers. */
public record ChangeStatusRequest(@NotNull AccountStatus status, @Size(max = 1000) String reason) {
}
