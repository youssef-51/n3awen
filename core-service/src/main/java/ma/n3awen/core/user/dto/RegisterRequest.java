package ma.n3awen.core.user.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.UserType;

/** US-01 : inscription donateur ou association. Les champs association sont requis si type = ASSOCIATION ; donorCategory est requis si type = DONOR. */
public record RegisterRequest(
        @NotNull UserType type,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 72) String password,
        @Pattern(regexp = "^\\+?[0-9 ]{8,20}$", message = "téléphone invalide") String phone,
        @Size(max = 100) String quartier,
        @Size(max = 255) String address,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Pattern(regexp = "fr|ar|en") String locale,
        @Size(max = 200) String legalName,
        @Size(max = 100) String registrationNumber,
        @Size(max = 150) String managerName,
        @Size(max = 30) String managerPhone,
        DonorCategory donorCategory) {
}
