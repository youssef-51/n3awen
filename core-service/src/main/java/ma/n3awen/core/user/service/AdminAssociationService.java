package ma.n3awen.core.user.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationVerified;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.user.dto.AdminAssociationResponse;
import ma.n3awen.core.user.dto.DocumentUrlResponse;
import ma.n3awen.core.user.entity.AssociationProfile;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.VerificationDecision;
import ma.n3awen.core.user.model.VerificationStatus;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-03 (2/2, N3W-14) : l'admin examine et décide sur les dossiers d'association. */
@Service
@RequiredArgsConstructor
public class AdminAssociationService {

    static final Duration DOCUMENT_URL_VALIDITY = Duration.ofMinutes(5);

    private final AssociationProfileRepository profiles;
    private final UserRepository users;
    private final DocumentStorage storage;
    private final MatchingService matching;
    private final OutboxService outbox;
    private final AdminActionLog adminLog;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AdminAssociationResponse> list(VerificationStatus status, int page, int size) {
        var result = profiles.findByVerificationStatusAndDocumentKeyIsNotNull(status,
                PageRequest.of(page, Math.min(size, 50), Sort.by("createdAt")));
        Map<UUID, User> accounts = users.findAllById(
                        result.getContent().stream().map(AssociationProfile::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return PageResponse.of(result, p -> toResponse(p, accounts.get(p.getUserId())));
    }

    @Transactional
    public void decide(UUID adminId, UUID associationId, VerificationDecision decision, String reason) {
        AssociationProfile profile = profiles.findById(associationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ASSOCIATION_NOT_FOUND));
        if (profile.getVerificationStatus() != VerificationStatus.PENDING || profile.getDocumentKey() == null) {
            throw new BusinessException(ErrorCode.VERIFICATION_NOT_PENDING,
                    "Ce dossier n'est pas en attente de décision");
        }
        boolean reasonRequired = decision != VerificationDecision.APPROVED;
        if (reasonRequired && (reason == null || reason.isBlank())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Un motif est obligatoire pour cette décision");
        }

        Instant now = clock.instant();
        String cleanReason = reasonRequired ? reason.trim() : null;
        switch (decision) {
            case APPROVED -> {
                profile.approve(adminId, now);
                users.updateStatus(associationId, AccountStatus.ACTIVE, now);
                matching.refreshAssociation(associationId); // elle reçoit désormais les notifications de dons proches
            }
            case REJECTED -> {
                profile.reject(adminId, cleanReason, now);
                users.updateStatus(associationId, AccountStatus.REJECTED, now);
            }
            case MORE_INFO -> profile.requestMoreInfo(adminId, cleanReason, now); // le compte reste PENDING
        }

        adminLog.record(adminId, "VERIFY_ASSOCIATION_" + decision.name(), "ASSOCIATION", associationId, cleanReason);
        // notification-service prévient l'association (centre de notifications + email), voir N3W-32.
        outbox.publish(Topics.ASSOCIATION_VERIFIED, associationId,
                new AssociationVerified(associationId, decision.name(), cleanReason));
    }

    @Transactional(readOnly = true)
    public DocumentUrlResponse documentUrl(UUID associationId) {
        AssociationProfile profile = profiles.findById(associationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ASSOCIATION_NOT_FOUND));
        if (profile.getDocumentKey() == null) {
            throw new BusinessException(ErrorCode.ASSOCIATION_NOT_FOUND, "Aucun document déposé");
        }
        return new DocumentUrlResponse(storage.presignedUrl(profile.getDocumentKey(), DOCUMENT_URL_VALIDITY),
                DOCUMENT_URL_VALIDITY.toSeconds());
    }

    private static AdminAssociationResponse toResponse(AssociationProfile p, User user) {
        return new AdminAssociationResponse(p.getUserId(), user == null ? null : user.getName(),
                user == null ? null : user.getEmail(), user == null ? null : user.getPhone(), p.getLegalName(),
                p.getRegistrationNumber(), p.getRegistrationDate(), p.getManagerName(), p.getManagerPhone(),
                p.getDistributionAddress(), p.getVerificationStatus(), p.getRejectionReason());
    }
}
