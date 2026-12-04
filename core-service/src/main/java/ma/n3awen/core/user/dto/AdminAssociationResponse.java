package ma.n3awen.core.user.dto;

import java.time.LocalDate;
import java.util.UUID;
import ma.n3awen.core.user.model.VerificationStatus;

/** Dossier d'association tel que l'admin le voit dans « Associations à valider ». */
public record AdminAssociationResponse(
        UUID id,
        String name,
        String email,
        String phone,
        String legalName,
        String registrationNumber,
        LocalDate registrationDate,
        String managerName,
        String managerPhone,
        String distributionAddress,
        VerificationStatus status,
        String reason) {
}
