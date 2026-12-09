package ma.n3awen.core.moderation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * hidden=true masque un don en ligne, hidden=false rétablit un don masqué. {@code delete=true} (avec hidden=true)
 * supprime le don : il passe en CANCELLED. Le motif est obligatoire pour masquer ou supprimer.
 */
public record DonationVisibilityRequest(@NotNull Boolean hidden, Boolean delete, @Size(max = 1000) String reason) {
}
