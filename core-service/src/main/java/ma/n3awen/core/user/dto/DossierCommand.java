package ma.n3awen.core.user.dto;

import java.time.LocalDate;

/** Données du dossier déposé (CDC 6.1). `document` : octets du scan (PDF, JPG ou PNG), peut être null en cas de complément. */
public record DossierCommand(
        String legalName,
        String registrationNumber,
        LocalDate registrationDate,
        String managerName,
        String managerPhone,
        String distributionAddress,
        byte[] document) {
}
