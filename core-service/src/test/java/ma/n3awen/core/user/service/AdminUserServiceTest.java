package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.audit.AdminActionLog;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AdminUserRepository;
import ma.n3awen.core.user.repository.RefreshTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;

class AdminUserServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final AdminUserRepository adminUsers = mock(AdminUserRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
    private final AccountActivityReleaser activity = mock(AccountActivityReleaser.class);
    private final MatchingService matching = mock(MatchingService.class);
    private final AdminActionLog adminLog = mock(AdminActionLog.class);
    private final AdminUserService service = new AdminUserService(adminUsers, users, refreshTokens, activity,
            matching, adminLog, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID adminId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    private User account(UserType type, AccountStatus status) {
        User u = new User(userId, type, status, "Compte", "c@test.ma", true, "hash", "fr");
        when(users.findById(userId)).thenReturn(Optional.of(u));
        return u;
    }

    private void assertRefused(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void suspending_an_account_releases_its_activity_ends_its_sessions_and_is_logged() {
        User donor = account(UserType.DONOR, AccountStatus.ACTIVE);

        service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "  Signalements répétés ");

        verify(users).updateStatus(userId, AccountStatus.SUSPENDED, NOW);
        verify(refreshTokens).revokeAllForUser(userId);
        verify(activity).release(donor, NOW);
        verify(adminLog).record(adminId, "SET_STATUS_SUSPENDED", "DONOR", userId, "Signalements répétés");
        verifyNoInteractions(matching);
    }

    @Test
    void banning_an_association_releases_its_reservations_and_removes_it_from_matching() {
        User association = account(UserType.ASSOCIATION, AccountStatus.ACTIVE);

        service.changeStatus(adminId, userId, AccountStatus.BANNED, "Revente de dons");

        verify(users).updateStatus(userId, AccountStatus.BANNED, NOW);
        verify(refreshTokens).revokeAllForUser(userId);
        verify(activity).release(association, NOW);
        verify(matching).refreshAssociation(userId);
        verify(adminLog).record(adminId, "SET_STATUS_BANNED", "ASSOCIATION", userId, "Revente de dons");
    }

    @Test
    void reactivating_a_suspended_association_puts_it_back_in_matching_without_touching_donations() {
        account(UserType.ASSOCIATION, AccountStatus.SUSPENDED);

        service.changeStatus(adminId, userId, AccountStatus.ACTIVE, null);

        verify(users).updateStatus(userId, AccountStatus.ACTIVE, NOW);
        verify(matching).refreshAssociation(userId);
        verify(refreshTokens, never()).revokeAllForUser(any());
        verifyNoInteractions(activity);
        verify(adminLog).record(adminId, "SET_STATUS_ACTIVE", "ASSOCIATION", userId, null);
    }

    @Test
    void a_reason_is_mandatory_to_suspend_or_ban() {
        account(UserType.DONOR, AccountStatus.ACTIVE);

        assertRefused(ErrorCode.VALIDATION_ERROR,
                () -> service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "  "));
        assertRefused(ErrorCode.VALIDATION_ERROR,
                () -> service.changeStatus(adminId, userId, AccountStatus.BANNED, null));

        verify(users, never()).updateStatus(any(), any(), any());
        verifyNoInteractions(adminLog);
    }

    @Test
    void a_ban_is_final() {
        account(UserType.DONOR, AccountStatus.BANNED);

        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.changeStatus(adminId, userId, AccountStatus.ACTIVE, "pardon"));
        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "x"));
    }

    @Test
    void only_active_accounts_can_be_suspended_and_a_suspension_can_become_a_ban() {
        account(UserType.DONOR, AccountStatus.PENDING);
        assertRefused(ErrorCode.INVALID_STATUS_TRANSITION,
                () -> service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "x"));

        assertThat(AdminUserService.allowed(AccountStatus.SUSPENDED, AccountStatus.BANNED)).isTrue();
        assertThat(AdminUserService.allowed(AccountStatus.ACTIVE, AccountStatus.ACTIVE)).isFalse();
        assertThat(AdminUserService.allowed(AccountStatus.SUSPENDED, AccountStatus.SUSPENDED)).isFalse();
        assertThat(AdminUserService.allowed(AccountStatus.REJECTED, AccountStatus.ACTIVE)).isFalse();
        assertThat(AdminUserService.allowed(AccountStatus.DELETED, AccountStatus.ACTIVE)).isFalse();
    }

    @Test
    void an_administrator_account_cannot_be_changed() {
        account(UserType.ADMIN, AccountStatus.ACTIVE);

        assertRefused(ErrorCode.FORBIDDEN,
                () -> service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "x"));
    }

    @Test
    void an_unknown_account_is_a_404() {
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertRefused(ErrorCode.USER_NOT_FOUND,
                () -> service.changeStatus(adminId, userId, AccountStatus.SUSPENDED, "x"));
    }

    @Test
    void other_target_statuses_are_refused() {
        assertRefused(ErrorCode.VALIDATION_ERROR,
                () -> service.changeStatus(adminId, userId, AccountStatus.DELETED, "x"));
        assertRefused(ErrorCode.VALIDATION_ERROR,
                () -> service.changeStatus(adminId, userId, AccountStatus.PENDING, "x"));
    }

    @Test
    void the_list_is_paginated_with_a_capped_page_size() {
        when(adminUsers.count(UserType.DONOR, null)).thenReturn(45L);
        when(adminUsers.search(UserType.DONOR, null, 50, 0)).thenReturn(List.of());

        var page = service.list(UserType.DONOR, null, -3, 500);

        assertThat(page.size()).isEqualTo(50);
        assertThat(page.page()).isZero();
        assertThat(page.totalElements()).isEqualTo(45);
        assertThat(page.totalPages()).isEqualTo(1);
    }
}
