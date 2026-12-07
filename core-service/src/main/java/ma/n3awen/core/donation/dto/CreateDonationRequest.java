package ma.n3awen.core.donation.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;

/**
 * US-07 : seuls titre, quantité et heure limite sont obligatoires (plus la certification d'hygiène, CDC 14.4).
 * Valeurs par défaut : type AUTRE ; poids = quantité × 0,5 kg si non fourni.
 */
public record CreateDonationRequest(
        @NotBlank @Size(max = 150) String title,
        @NotNull @Min(1) @Max(10000) Integer quantity,
        @NotNull @Future Instant expireAt,
        @NotNull @AssertTrue(message = "La certification d'hygiène est obligatoire") Boolean hygieneCertified,
        DonationType type,
        @DecimalMin("0.01") @DecimalMax("9999.99") BigDecimal weightKg,
        @Size(max = 2000) String description,
        StorageType storage,
        @Size(max = 20) List<@Pattern(regexp = "[A-Za-z0-9_]{1,50}") String> allergens,
        @Size(max = 255) String photoKey) {
}
