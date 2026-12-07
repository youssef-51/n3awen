package ma.n3awen.core.reservation.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Confirmation de collecte : soit le code à 6 chiffres dicté par l'association, soit le jeton lu dans son QR code
 * (qrToken, N3W-25). Un seul des deux : le service refuse les deux absents ou les deux présents.
 */
public record CollectRequest(
        @Pattern(regexp = "^\\d{6}$", message = "6 chiffres attendus") String code,
        @Size(max = 200) String qrToken) {
}
