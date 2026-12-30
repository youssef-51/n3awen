package ma.n3awen.core.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResendConfirmationRequest(@NotBlank @Email @Size(max = 255) String email) {
}
