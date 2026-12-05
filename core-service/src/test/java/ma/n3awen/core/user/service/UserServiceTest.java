package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class UserServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final UserService service = new UserService(users);
    private final UUID id = UUID.randomUUID();

    private void account(UserType type, AccountStatus status) {
        when(users.findById(id)).thenReturn(Optional.of(
                new User(id, type, status, "Test", "a@b.ma", true, "hash", "fr")));
    }

    @Test
    void active_association_is_allowed() {
        account(UserType.ASSOCIATION, AccountStatus.ACTIVE);
        assertThatCode(() -> service.requireActiveAssociation(id)).doesNotThrowAnyException();
    }

    @Test
    void pending_rejected_or_suspended_association_gets_403() {
        for (AccountStatus status : new AccountStatus[] {AccountStatus.PENDING, AccountStatus.REJECTED, AccountStatus.SUSPENDED}) {
            account(UserType.ASSOCIATION, status);
            assertThatThrownBy(() -> service.requireActiveAssociation(id))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> org.assertj.core.api.Assertions.assertThat(e.code().status().value()).isEqualTo(403));
        }
    }

    @Test
    void donor_cannot_use_association_features() {
        account(UserType.DONOR, AccountStatus.ACTIVE);
        assertThatThrownBy(() -> service.requireActiveAssociation(id))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private void associationBlockedUntil(Instant blockedUntil) {
        var user = new User(id, UserType.ASSOCIATION, AccountStatus.ACTIVE, "Test", "a@b.ma", true, "hash", "fr");
        ReflectionTestUtils.setField(user, "blockedUntil", blockedUntil);
        when(users.findById(id)).thenReturn(Optional.of(user));
    }

    @Test
    void association_blocked_until_a_future_date_cannot_reserve_and_gets_the_end_date() {
        Instant until = NOW.plusSeconds(3600);
        associationBlockedUntil(until);

        assertThatThrownBy(() -> service.requireCanReserve(id, NOW))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    org.assertj.core.api.Assertions.assertThat(e.code()).isEqualTo(ErrorCode.ASSOCIATION_BLOCKED);
                    org.assertj.core.api.Assertions.assertThat(e.details()).containsEntry("blockedUntil", until.toString());
                });
    }

    @Test
    void association_whose_block_has_ended_or_never_blocked_can_reserve() {
        associationBlockedUntil(NOW.minusSeconds(1));
        assertThatCode(() -> service.requireCanReserve(id, NOW)).doesNotThrowAnyException();

        associationBlockedUntil(null);
        assertThatCode(() -> service.requireCanReserve(id, NOW)).doesNotThrowAnyException();
    }

    @Test
    void non_active_association_cannot_reserve() {
        account(UserType.ASSOCIATION, AccountStatus.PENDING);

        assertThatThrownBy(() -> service.requireCanReserve(id, NOW))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }
}
