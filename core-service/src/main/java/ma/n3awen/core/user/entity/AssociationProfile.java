package ma.n3awen.core.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ma.n3awen.core.user.model.VerificationStatus;

/** Dossier de vérification d'une association (un par compte ASSOCIATION). */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "association_profiles")
public class AssociationProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName;

    @Column(name = "registration_number", nullable = false, length = 100)
    private String registrationNumber;

    @Column(name = "registration_date")
    private LocalDate registrationDate;

    @Column(name = "document_key", length = 255)
    private String documentKey;

    @Column(name = "manager_name", length = 150)
    private String managerName;

    @Column(name = "manager_phone", length = 30)
    private String managerPhone;

    @Column(name = "distribution_address", length = 255)
    private String distributionAddress;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 20)
    private VerificationStatus verificationStatus;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Profil créé à l'inscription : informations de base, dossier pas encore déposé. */
    public static AssociationProfile initial(UUID userId, String legalName, String registrationNumber,
                                             String managerName, String managerPhone, Instant now) {
        AssociationProfile p = new AssociationProfile();
        p.userId = userId;
        p.legalName = legalName;
        p.registrationNumber = registrationNumber;
        p.managerName = managerName;
        p.managerPhone = managerPhone;
        p.verificationStatus = VerificationStatus.PENDING;
        p.createdAt = now;
        return p;
    }

    /** Dépôt (ou nouveau dépôt après MORE_INFO) du dossier : repasse en PENDING. */
    public void submitDossier(String legalName, String registrationNumber, LocalDate registrationDate,
                              String managerName, String managerPhone, String distributionAddress,
                              String newDocumentKey) {
        this.legalName = legalName;
        this.registrationNumber = registrationNumber;
        this.registrationDate = registrationDate;
        this.managerName = managerName;
        this.managerPhone = managerPhone;
        this.distributionAddress = distributionAddress;
        if (newDocumentKey != null) {
            this.documentKey = newDocumentKey;
        }
        this.verificationStatus = VerificationStatus.PENDING;
        this.rejectionReason = null;
    }

    public void approve(UUID adminId, Instant now) {
        decide(VerificationStatus.APPROVED, null, adminId, now);
    }

    public void reject(UUID adminId, String reason, Instant now) {
        decide(VerificationStatus.REJECTED, reason, adminId, now);
    }

    public void requestMoreInfo(UUID adminId, String reason, Instant now) {
        decide(VerificationStatus.MORE_INFO, reason, adminId, now);
    }

    private void decide(VerificationStatus status, String reason, UUID adminId, Instant now) {
        this.verificationStatus = status;
        this.rejectionReason = reason;
        this.reviewedBy = adminId;
        this.reviewedAt = now;
    }
}
