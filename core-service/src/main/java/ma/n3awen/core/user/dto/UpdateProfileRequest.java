package ma.n3awen.core.user.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ma.n3awen.core.user.model.DonorCategory;

/**
 * US-04 : modification du profil. Un champ absent (null) reste inchangé ; phone, quartier et address vides
 * (chaîne vide) sont effacés. L'email et le type de compte ne se
 * modifient pas : ils ne figurent pas ici. photoKey vient de POST /api/users/me/photo ; removePhoto retire la photo.
 */
public record UpdateProfileRequest(
        @Size(min = 1, max = 150) String name,
        @Pattern(regexp = "^(\\+?[0-9 ]{8,20})?$", message = "téléphone invalide") String phone,
        @Size(max = 100) String quartier,
        @Size(max = 255) String address,
        @Pattern(regexp = "fr|ar|en") String locale,
        @Size(max = 255) String photoKey,
        Boolean removePhoto,
        Boolean geolocationConsent,
        DonorCategory donorCategory) {
}
