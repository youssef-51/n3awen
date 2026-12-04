package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;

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
}
