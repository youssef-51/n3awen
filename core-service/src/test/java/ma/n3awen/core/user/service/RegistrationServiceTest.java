package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import ma.n3awen.core.user.repository.EmailVerificationTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** N3W-74 : la catégorie du donateur (restaurant, boulangerie...) est obligatoire à l'inscription d'un donateur. */
class RegistrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final AssociationProfileRepository profiles = mock(AssociationProfileRepository.class);
    private final EmailVerificationTokenRepository tokens = mock(EmailVerificationTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final N3awenProperties props = mock(N3awenProperties.class);
    private final RegistrationService service = new RegistrationService(users, profiles, tokens, encoder,
            Clock.fixed(NOW, ZoneOffset.UTC), props);

    private static RegisterRequest request(UserType type, DonorCategory category) {
        return new RegisterRequest(type, "Boulangerie Talborjt", "karim@test.ma", "motdepasse1", null, null, null,
                31.63, -8.0, "fr", type == UserType.ASSOCIATION ? "Association Amal" : null,
                type == UserType.ASSOCIATION ? "RC-1" : null, null, null, category);
    }

    @Test
    void a_donor_must_say_who_they_are() {
        assertThatThrownBy(() -> service.register(request(UserType.DONOR, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));

        verify(users, never()).insert(any(), any(), any(), any(), any(), any(), any(), any(), any(), anyDouble(),
                anyDouble(), any(), any(), any());
    }

    @Test
    void a_donor_category_is_stored_with_the_account() {
        service.register(request(UserType.DONOR, DonorCategory.BOULANGERIE));

        verify(users).insert(any(), eq("DONOR"), eq("ACTIVE"), eq("Boulangerie Talborjt"), eq("karim@test.ma"), any(),
                any(), any(), any(), eq(31.63), eq(-8.0), eq("fr"), eq("BOULANGERIE"), eq(NOW));
    }

    @Test
    void an_association_does_not_keep_a_donor_category() {
        service.register(request(UserType.ASSOCIATION, DonorCategory.HOTEL));

        verify(users).insert(any(), eq("ASSOCIATION"), eq("PENDING"), any(), any(), any(), any(), any(), any(),
                anyDouble(), anyDouble(), any(), eq(null), eq(NOW));
    }
}
