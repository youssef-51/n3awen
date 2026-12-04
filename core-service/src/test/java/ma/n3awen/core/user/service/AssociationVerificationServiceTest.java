package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.user.dto.DossierCommand;
import ma.n3awen.core.user.entity.AssociationProfile;
import ma.n3awen.core.user.model.VerificationStatus;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import org.junit.jupiter.api.Test;

class AssociationVerificationServiceTest {

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1'};

    private final AssociationProfileRepository profiles = mock(AssociationProfileRepository.class);
    private final DocumentStorage storage = mock(DocumentStorage.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private final AssociationVerificationService service = new AssociationVerificationService(profiles, storage, clock);

    private final UUID userId = UUID.randomUUID();

    private AssociationProfile profile() {
        return AssociationProfile.initial(userId, "Association Test", "REC-1", null, null, clock.instant());
    }

    private DossierCommand dossier(byte[] document) {
        return new DossierCommand("Association Al Amal", " rec-123 ", LocalDate.of(2020, 5, 1),
                "Fatima", "+212600000000", "Rue 1, Guéliz", document);
    }

    @Test
    void submit_stores_scan_and_sets_status_pending() {
        AssociationProfile p = profile();
        when(profiles.findById(userId)).thenReturn(Optional.of(p));
        when(storage.store(any(), any(), eq("application/pdf"))).thenAnswer(i -> i.getArgument(0));

        var res = service.submit(userId, dossier(PDF));

        assertThat(res.status()).isEqualTo(VerificationStatus.PENDING);
        assertThat(res.dossierSubmitted()).isTrue();
        assertThat(p.getRegistrationNumber()).isEqualTo("REC-123"); // normalisé
        assertThat(p.getDocumentKey()).startsWith("verification/" + userId + "/").endsWith(".pdf");
    }

    @Test
    void submit_refused_when_registration_number_belongs_to_another_account() {
        when(profiles.findById(userId)).thenReturn(Optional.of(profile()));
        when(profiles.existsByRegistrationNumberAndUserIdNot("REC-123", userId)).thenReturn(true);

        assertThatThrownBy(() -> service.submit(userId, dossier(PDF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.REGISTRATION_NUMBER_TAKEN));
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    void submit_refused_when_file_is_not_pdf_or_image() {
        when(profiles.findById(userId)).thenReturn(Optional.of(profile()));

        assertThatThrownBy(() -> service.submit(userId, dossier("pas un pdf".getBytes())))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    void submit_requires_scan_on_first_deposit() {
        when(profiles.findById(userId)).thenReturn(Optional.of(profile()));

        assertThatThrownBy(() -> service.submit(userId, dossier(null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getMessage()).contains("document"));
    }

    @Test
    void submit_refused_when_already_approved() {
        AssociationProfile p = profile();
        p.submitDossier("A", "REC-1", LocalDate.of(2020, 1, 1), "M", "0600", "adr", "k");
        // simule un dossier déjà validé
        var approved = mock(AssociationProfile.class);
        when(approved.getVerificationStatus()).thenReturn(VerificationStatus.APPROVED);
        when(profiles.findById(userId)).thenReturn(Optional.of(approved));

        assertThatThrownBy(() -> service.submit(userId, dossier(PDF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VERIFICATION_NOT_EDITABLE));
    }
}
