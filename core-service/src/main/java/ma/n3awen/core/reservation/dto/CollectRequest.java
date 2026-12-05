package ma.n3awen.core.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Code à 6 chiffres dicté par l'association. La validation par QR code (qrToken) arrive avec N3W-25. */
public record CollectRequest(
        @NotBlank @Pattern(regexp = "^\\d{6}$", message = "6 chiffres attendus") String code) {
}
