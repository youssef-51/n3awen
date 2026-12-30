package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.user.dto.DossierCommand;
import ma.n3awen.core.user.dto.VerificationStatusResponse;
import ma.n3awen.core.user.entity.AssociationProfile;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-03 (1/2, N3W-12) : dépôt du dossier de vérification d'une association. */
@Service
@RequiredArgsConstructor
public class AssociationVerificationService {

    static final int MAX_DOCUMENT_BYTES = 5 * 1024 * 1024;

    private final AssociationProfileRepository profiles;
    private final DocumentStorage storage;
    private final Clock clock;

    /** Met en forme un numéro de récépissé pour que "ab-12" et "AB-12 " comptent comme le même. */
    public static String normalizeRegistrationNumber(String raw) {
        return raw.trim().toUpperCase();
    }

    @Transactional(readOnly = true)
    public VerificationStatusResponse status(UUID userId) {
        AssociationProfile p = profile(userId);
        return toResponse(p);
    }

    @Transactional
    public VerificationStatusResponse submit(UUID userId, DossierCommand cmd) {
        AssociationProfile profile = profile(userId);
        if (!profile.getVerificationStatus().canSubmit()) {
            throw new BusinessException(ErrorCode.VERIFICATION_NOT_EDITABLE,
                    "Le dossier est déjà " + profile.getVerificationStatus() + " et ne peut plus être modifié");
        }
        validate(cmd, profile.getDocumentKey() == null);

        String number = normalizeRegistrationNumber(cmd.registrationNumber());
        if (profiles.existsByRegistrationNumberAndUserIdNot(number, userId)) {
            throw new BusinessException(ErrorCode.REGISTRATION_NUMBER_TAKEN);
        }

        String documentKey = null;
        if (cmd.document() != null && cmd.document().length > 0) {
            DocumentType type = DocumentType.detect(cmd.document());
            if (type == null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                        "Le scan doit être un fichier PDF, JPG ou PNG");
            }
            documentKey = storage.store("verification/" + userId + "/" + UUID.randomUUID() + type.extension,
                    cmd.document(), type.contentType);
        }

        profile.submitDossier(cmd.legalName().trim(), number, cmd.registrationDate(), cmd.managerName().trim(),
                cmd.managerPhone().trim(), cmd.distributionAddress().trim(), documentKey);
        return toResponse(profile);
    }

    private void validate(DossierCommand cmd, boolean documentRequired) {
        List<String> problems = new ArrayList<>();
        if (blank(cmd.legalName())) problems.add("legalName");
        if (blank(cmd.registrationNumber())) problems.add("registrationNumber");
        if (cmd.registrationDate() == null) {
            problems.add("registrationDate");
        } else if (cmd.registrationDate().isAfter(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC))) {
            problems.add("registrationDate (dans le futur)");
        }
        if (blank(cmd.managerName())) problems.add("managerName");
        if (blank(cmd.managerPhone())) problems.add("managerPhone");
        if (blank(cmd.distributionAddress())) problems.add("distributionAddress");
        tooLong(problems, "legalName", cmd.legalName(), 200);
        tooLong(problems, "registrationNumber", cmd.registrationNumber(), 100);
        tooLong(problems, "managerName", cmd.managerName(), 150);
        tooLong(problems, "managerPhone", cmd.managerPhone(), 30);
        tooLong(problems, "distributionAddress", cmd.distributionAddress(), 255);
        boolean hasDocument = cmd.document() != null && cmd.document().length > 0;
        if (documentRequired && !hasDocument) problems.add("document");
        if (hasDocument && cmd.document().length > MAX_DOCUMENT_BYTES) problems.add("document (5 Mo maximum)");
        if (!problems.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Champs manquants ou invalides : " + String.join(", ", problems));
        }
    }

    private AssociationProfile profile(UUID userId) {
        return profiles.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.FORBIDDEN,
                "Ce compte n'est pas une association"));
    }

    private static VerificationStatusResponse toResponse(AssociationProfile p) {
        return new VerificationStatusResponse(p.getVerificationStatus(), p.getDocumentKey() != null,
                p.getRejectionReason(), p.getLegalName(), p.getRegistrationNumber());
    }

    private static void tooLong(List<String> problems, String field, String value, int max) {
        if (value != null && value.strip().length() > max) problems.add(field + " (" + max + " caractères maximum)");
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** Type réel du fichier, déterminé par ses premiers octets (on ne fait pas confiance au Content-Type envoyé). */
    enum DocumentType {
        PDF(".pdf", "application/pdf"),
        JPEG(".jpg", "image/jpeg"),
        PNG(".png", "image/png");

        final String extension;
        final String contentType;

        DocumentType(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        static DocumentType detect(byte[] b) {
            if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return PDF;
            if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return JPEG;
            if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return PNG;
            return null;
        }
    }
}
