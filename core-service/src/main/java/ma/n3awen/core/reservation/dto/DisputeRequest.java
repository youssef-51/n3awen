package ma.n3awen.core.reservation.dto;

import jakarta.validation.constraints.Size;

/** Réclamation « j'étais sur place » : le motif est facultatif (1000 caractères au plus). */
public record DisputeRequest(@Size(max = 1000) String reason) {
}
