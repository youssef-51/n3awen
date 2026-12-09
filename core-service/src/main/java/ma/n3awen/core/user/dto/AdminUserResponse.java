package ma.n3awen.core.user.dto;

import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.model.VerificationStatus;

/** Une ligne de l'écran admin « Utilisateurs ». Les champs d'association sont nuls pour un donateur ou un admin. */
public record AdminUserResponse(
        UUID id,
        UserType type,
        AccountStatus status,
        String name,
        String email,
        VerificationStatus verificationStatus,
        String legalName,
        String registrationNumber,
        Instant createdAt) {
}
