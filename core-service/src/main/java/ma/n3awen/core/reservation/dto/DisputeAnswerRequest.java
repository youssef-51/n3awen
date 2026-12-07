package ma.n3awen.core.reservation.dto;

import jakarta.validation.constraints.NotNull;

/** Réponse du donateur : true = « oui, l'association est bien venue », false = « non ». */
public record DisputeAnswerRequest(@NotNull Boolean confirm) {
}
