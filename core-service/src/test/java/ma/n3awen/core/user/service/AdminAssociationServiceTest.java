package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.event.AssociationEvents.AssociationVerified;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.user.entity.AssociationProfile;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.VerificationDecision;
import ma.n3awen.core.user.model.VerificationStatus;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;

class AdminAssociationServiceTest {

    private final AssociationProfileRepository profiles = mock(AssociationProfileRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final DocumentStorage storage = mock(DocumentStorage.class);
    private final MatchingService matching = mock(MatchingService.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final AdminActionLog adminLog = mock(AdminActionLog.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private final AdminAssociationService service =
            new AdminAssociationService(profiles, users, storage, matching, outbox, adminLog, clock);

    private final UUID adminId = UUID.randomUUID();
    private final UUID assoId = UUID.randomUUID();

    private AssociationProfile submittedDossier() {
        AssociationProfile p = AssociationProfile.initial(assoId, "Al Amal", "REC-1", null, null, clock.instant());
        p.submitDossier("Al Amal", "REC-1", LocalDate.of(2020, 1, 1), "Fatima", "0600", "Rue 1", "verification/k.pdf");
        when(profiles.findById(assoId)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void approve_activates_account_logs_and_publishes_event() {
        AssociationProfile p = submittedDossier();

        service.decide(adminId, assoId, VerificationDecision.APPROVED, null);

        assertThat(p.getVerificationStatus()).isEqualTo(VerificationStatus.APPROVED);
        assertThat(p.getReviewedBy()).isEqualTo(adminId);
        verify(users).updateStatus(assoId, AccountStatus.ACTIVE, clock.instant());
        verify(matching).refreshAssociation(assoId); // elle entre dans l'index Redis Geo
        verify(adminLog).record(adminId, "VERIFY_ASSOCIATION_APPROVED", "ASSOCIATION", assoId, null);
        verify(outbox).publish(eq(Topics.ASSOCIATION_VERIFIED), eq(assoId),
                eq(new AssociationVerified(assoId, "APPROVED", null)));
    }

    @Test
    void reject_requires_a_reason() {
        submittedDossier();

        assertThatThrownBy(() -> service.decide(adminId, assoId, VerificationDecision.REJECTED, "  "))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(users, never()).updateStatus(any(), any(), any());
        verify(outbox, never()).publish(any(), any(), any());
    }

    @Test
    void reject_with_reason_marks_account_rejected() {
        AssociationProfile p = submittedDossier();

        service.decide(adminId, assoId, VerificationDecision.REJECTED, "Récépissé illisible");

        assertThat(p.getVerificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(p.getRejectionReason()).isEqualTo("Récépissé illisible");
        verify(users).updateStatus(assoId, AccountStatus.REJECTED, clock.instant());
        verifyNoInteractions(matching); // une association rejetée n'a jamais été indexée
    }

    @Test
    void more_info_keeps_account_pending() {
        AssociationProfile p = submittedDossier();

        service.decide(adminId, assoId, VerificationDecision.MORE_INFO, "Ajoutez la date du récépissé");

        assertThat(p.getVerificationStatus()).isEqualTo(VerificationStatus.MORE_INFO);
        verify(users, never()).updateStatus(any(), any(), any());
        verifyNoInteractions(matching);
        verify(outbox).publish(eq(Topics.ASSOCIATION_VERIFIED), eq(assoId), any());
    }

    @Test
    void cannot_decide_twice() {
        AssociationProfile p = submittedDossier();
        p.approve(adminId, clock.instant());

        assertThatThrownBy(() -> service.decide(adminId, assoId, VerificationDecision.REJECTED, "x"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VERIFICATION_NOT_PENDING));
    }

    @Test
    void unknown_association_is_404() {
        when(profiles.findById(assoId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(adminId, assoId, VerificationDecision.APPROVED, null))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_NOT_FOUND));
    }

    @Test
    void document_url_is_signed_for_five_minutes() {
        submittedDossier();
        when(storage.presignedUrl("verification/k.pdf", Duration.ofMinutes(5))).thenReturn("http://minio/signed");

        var res = service.documentUrl(assoId);

        assertThat(res.url()).isEqualTo("http://minio/signed");
        assertThat(res.expiresInSeconds()).isEqualTo(300);
    }
}
