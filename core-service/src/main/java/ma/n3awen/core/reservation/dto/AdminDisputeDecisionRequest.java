package ma.n3awen.core.reservation.dto;

import jakarta.validation.constraints.NotNull;

/** Décision d'un administrateur : accept = true donne raison à l'association. */
public record AdminDisputeDecisionRequest(@NotNull Boolean accept) {
}
