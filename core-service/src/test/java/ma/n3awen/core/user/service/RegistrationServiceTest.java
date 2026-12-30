package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.RegisterRequest;
import ma.n3awen.core.user.entity.EmailVerificationToken;
import ma.n3awen.core.user.entity.User;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.AssociationProfileRepository;
import ma.n3awen.core.user.repository.EmailVerificationTokenRepository;
import ma.n3awen.core.user.repository.UserRepository;
import ma.n3awen.core.user.event.EmailVerificationRequested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

/** N3W-74 : la catégorie du donateur (restaurant, boulangerie...) est obligatoire à l'inscription d'un donateur. */
class RegistrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final AssociationProfileRepository profiles = mock(AssociationProfileRepository.class);
    private final EmailVerificationTokenRepository tokens = mock(EmailVerificationTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final N3awenProperties props = mock(N3awenProperties.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final RegistrationService service = new RegistrationService(users, profiles, tokens, encoder,
            Clock.fixed(NOW, ZoneOffset.UTC), props, events);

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

    @Test
    void the_confirmation_email_is_requested_with_a_link_that_carries_the_token() {
        service.register(request(UserType.DONOR, DonorCategory.BOULANGERIE));

        var captor = ArgumentCaptor.forClass(EmailVerificationRequested.class);
        verify(events).publishEvent(captor.capture());
        EmailVerificationRequested event = captor.getValue();
        assertThat(event.email()).isEqualTo("karim@test.ma");
        assertThat(event.name()).isEqualTo("Boulangerie Talborjt");
        assertThat(event.locale()).isEqualTo("fr");
        assertThat(event.link()).contains("/confirm-email?token=").doesNotEndWith("token=");
    }

    @Test
    void no_email_is_requested_when_the_registration_is_refused() {
        assertThatThrownBy(() -> service.register(request(UserType.DONOR, null)))
                .isInstanceOf(BusinessException.class);

        verify(events, never()).publishEvent(any(Object.class));
    }

    // --- Renvoi du lien de confirmation ---

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private void givenAccount(boolean emailVerified) {
        when(users.findByEmailIgnoreCase("karim@test.ma")).thenReturn(Optional.of(new User(USER_ID, UserType.DONOR,
                AccountStatus.ACTIVE, "Karim", "karim@test.ma", emailVerified, "hash", "ar")));
    }

    private static EmailVerificationToken tokenSentAt(Instant createdAt) {
        return new EmailVerificationToken(UUID.randomUUID(), USER_ID, "hash", createdAt.plusSeconds(86400), createdAt);
    }

    @Test
    void resend_sends_a_new_link_and_cancels_the_previous_ones() {
        givenAccount(false);
        when(tokens.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(tokenSentAt(NOW.minusSeconds(3600))));

        service.resendConfirmation("  Karim@Test.ma ");

        verify(tokens).invalidateAllFor(USER_ID);
        verify(tokens).save(any(EmailVerificationToken.class));
        var captor = ArgumentCaptor.forClass(EmailVerificationRequested.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("karim@test.ma");
        assertThat(captor.getValue().locale()).isEqualTo("ar");
        assertThat(captor.getValue().link()).contains("/confirm-email?token=");
    }

    @Test
    void resend_waits_one_minute_between_two_sends() {
        givenAccount(false);
        when(tokens.findFirstByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(Optional.of(tokenSentAt(NOW.minusSeconds(30))));

        service.resendConfirmation("karim@test.ma");

        verify(events, never()).publishEvent(any(Object.class));
        verify(tokens, never()).invalidateAllFor(any());
    }

    @Test
    void resend_does_nothing_for_an_already_confirmed_account() {
        givenAccount(true);

        service.resendConfirmation("karim@test.ma");

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void resend_does_not_reveal_unknown_addresses() {
        when(users.findByEmailIgnoreCase("inconnu@test.ma")).thenReturn(Optional.empty());

        assertThatCode(() -> service.resendConfirmation("inconnu@test.ma")).doesNotThrowAnyException();

        verify(events, never()).publishEvent(any(Object.class));
    }
}
