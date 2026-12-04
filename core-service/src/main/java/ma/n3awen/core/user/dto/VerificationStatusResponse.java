package ma.n3awen.core.user.dto;

import ma.n3awen.core.user.model.VerificationStatus;

/** État du dossier visible par l'association. */
public record VerificationStatusResponse(
        VerificationStatus status,
        boolean dossierSubmitted,
        String rejectionReason,
        String legalName,
        String registrationNumber) {
}
