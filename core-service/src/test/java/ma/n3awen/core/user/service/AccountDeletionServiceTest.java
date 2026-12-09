package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.DocumentStorage;
import ma.n3awen.core.shared.storage.PhotoStorage;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AccountDeletionRepository;
import ma.n3awen.core.user.repository.AccountDeletionRepository.Files;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;

class AccountDeletionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final AccountDeletionRepository deletion = mock(AccountDeletionRepository.class);
    private final AccountActivityReleaser activity = mock(AccountActivityReleaser.class);
    private final MatchingService matching = mock(MatchingService.class);
    private final PhotoStorage photos = mock(PhotoStorage.class);
    private final DocumentStorage documents = mock(DocumentStorage.class);
    private final AccountDeletionService service = new AccountDeletionService(users, deletion, activity, matching,
            photos, documents, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID userId = UUID.randomUUID();

    private User account(UserType type, AccountStatus status) {
        User u = new User(userId, type, status, "Compte", "c@test.ma", true, "hash", "fr");
        when(users.findById(userId)).thenReturn(Optional.of(u));
        return u;
    }

    private void assertRefused(ErrorCode code) {
        assertThatThrownBy(() -> service.delete(userId)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
        verifyNoInteractions(deletion, activity, photos, documents);
    }

    @Test
    void a_donor_is_released_then_anonymized_and_his_photo_is_removed() {
        User donor = account(UserType.DONOR, AccountStatus.ACTIVE);
        when(deletion.anonymize(userId, NOW)).thenReturn(Optional.of(new Files("profiles/p.jpg", null)));

        service.delete(userId);

        var order = inOrder(activity, deletion);
        order.verify(activity).release(donor, NOW);
        order.verify(deletion).anonymize(userId, NOW);
        verify(photos).delete("profiles/p.jpg");
        verifyNoInteractions(documents, matching);
    }

    @Test
    void an_association_leaves_the_matching_index_and_its_scan_is_removed() {
        account(UserType.ASSOCIATION, AccountStatus.ACTIVE);
        when(deletion.anonymize(userId, NOW)).thenReturn(Optional.of(new Files(null, "verification/k.pdf")));

        service.delete(userId);

        verify(matching).refreshAssociation(userId);
        verify(documents).delete("verification/k.pdf");
        verify(photos, never()).delete(any());
    }

    @Test
    void a_storage_failure_does_not_undo_the_deletion() {
        account(UserType.DONOR, AccountStatus.ACTIVE);
        when(deletion.anonymize(userId, NOW)).thenReturn(Optional.of(new Files("profiles/p.jpg", null)));
        doThrow(new IllegalStateException("MinIO indisponible")).when(photos).delete("profiles/p.jpg");

        service.delete(userId); // pas d'exception : la base est déjà anonymisée, le fichier sera purgé à la main

        verify(deletion).anonymize(userId, NOW);
    }

    @Test
    void an_administrator_cannot_delete_his_account() {
        account(UserType.ADMIN, AccountStatus.ACTIVE);
        assertRefused(ErrorCode.FORBIDDEN);
    }

    @Test
    void a_suspended_banned_or_already_deleted_account_cannot_be_deleted_through_the_api() {
        for (AccountStatus status : new AccountStatus[] {AccountStatus.SUSPENDED, AccountStatus.BANNED,
                AccountStatus.DELETED, AccountStatus.REJECTED}) {
            account(UserType.DONOR, status);
            assertRefused(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
    }

    @Test
    void an_unknown_account_is_a_404() {
        when(users.findById(userId)).thenReturn(Optional.empty());
        assertRefused(ErrorCode.USER_NOT_FOUND);
    }
}
