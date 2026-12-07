package ma.n3awen.core.donation.dto;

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
 * US-12 : modification d'un don disponible. Titre, quantité et heure limite sont toujours renvoyés ; les autres
 * champs sont facultatifs et un champ absent reste inchangé (le frontend n'édite pas tout). La position du don
 * (celle du donateur à la création) et la certification d'hygiène ne changent pas.
 * Allergènes : absents = inchangés, liste vide = tous retirés. La conservation peut être changée mais pas effacée.
 */
public record UpdateDonationRequest(
        @NotBlank @Size(max = 150) String title,
        @NotNull @Min(1) @Max(10000) Integer quantity,
        @NotNull @Future Instant expireAt,
        DonationType type,
        @DecimalMin("0.01") @DecimalMax("9999.99") BigDecimal weightKg,
        @Size(max = 2000) String description,
        StorageType storage,
        @Size(max = 20) List<@Pattern(regexp = "[A-Za-z0-9_]{1,50}") String> allergens,
        @Size(max = 255) String photoKey) {
}
