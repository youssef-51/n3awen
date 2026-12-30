package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.user.dto.UpdateProfileRequest;
import ma.n3awen.core.user.dto.UserProfileResponse;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.DonorCategory;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;

class UserProfileServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private final UserProfileRepository repository = mock(UserProfileRepository.class);
    private final UserProfileService service =
            new UserProfileService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID user = UUID.randomUUID();

    private UserProfileResponse profile() {
        return new UserProfileResponse(user, UserType.DONOR, AccountStatus.ACTIVE, "Alice", "a@test.ma", null, null,
                null, 31.63, -8.0, 0, null, "fr", null, false, null, List.of(), List.of(), null, null);
    }

    private static UpdateProfileRequest request(String name, String phone, String photoKey, Boolean removePhoto,
                                                Boolean consent) {
        return new UpdateProfileRequest(name, phone, null, null, null, photoKey, removePhoto, consent, null);
    }

    private void assertValidation(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(repository, never()).update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any());
    }

    @Test
    void get_returns_the_profile() {
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        assertThat(service.get(user).name()).isEqualTo("Alice");
    }

    @Test
    void get_of_an_unknown_account_is_refused() {
        when(repository.find(user)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(user)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }

    @Test
    void update_trims_text_and_leaves_absent_fields_unchanged() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, request("  Alice B  ", " +212600000000 ", null, null, null));

        verify(repository).update(user, "Alice B", "+212600000000", null, null, null, null, false, null, NOW);
    }

    @Test
    void update_turns_blank_optional_fields_into_empty_strings_so_they_are_cleared() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, new UpdateProfileRequest(null, "  ", "", "   ", null, null, null, null, null));

        verify(repository).update(user, null, "", "", "", null, null, false, null, NOW);
    }

    @Test
    void update_passes_the_consent_choice_through_with_the_current_time() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, request(null, null, null, null, true));
        service.update(user, request(null, null, null, null, false));

        verify(repository).update(user, null, null, null, null, null, null, false, true, NOW);
        verify(repository).update(user, null, null, null, null, null, null, false, false, NOW);
    }

    @Test
    void update_changes_the_donor_category_when_given() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.updateDonorCategory(user, "HOTEL", NOW)).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, new UpdateProfileRequest(null, null, null, null, null, null, null, null, DonorCategory.HOTEL));

        verify(repository).updateDonorCategory(user, "HOTEL", NOW);
    }

    @Test
    void update_leaves_the_donor_category_alone_when_absent() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, request("Alice", null, null, null, null));

        verify(repository, never()).updateDonorCategory(any(), any(), any());
    }

    @Test
    void update_refuses_a_donor_category_for_an_account_that_is_not_a_donor() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.updateDonorCategory(any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.update(user,
                new UpdateProfileRequest(null, null, null, null, null, null, null, null, DonorCategory.RESTAURANT)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    private UserProfileResponse profileWithQuartier(String quartier) {
        var p = profile();
        return new UserProfileResponse(p.id(), p.type(), p.status(), p.name(), p.email(), p.phone(), quartier,
                p.address(), p.latitude(), p.longitude(), p.points(), p.blockedUntil(), p.locale(), p.photoUrl(),
                p.geolocationConsent(), p.geolocationConsentAt(), p.badges(), p.earnedBadges(),
                p.verificationStatus(), p.donorCategory());
    }

    private UpdateProfileRequest quartierRequest(String quartier) {
        return new UpdateProfileRequest(null, null, quartier, null, null, null, null, null, null);
    }

    @Test
    void update_saves_a_quartier_of_the_list_under_its_official_name() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, quartierRequest(" gueliz "));

        verify(repository).update(user, null, null, "Guéliz", null, null, null, false, null, NOW);
    }

    @Test
    void update_refuses_a_quartier_outside_the_list() {
        when(repository.find(user)).thenReturn(Optional.of(profileWithQuartier("Guéliz")));

        assertValidation(() -> service.update(user, quartierRequest("Paris")));
    }

    @Test
    void update_lets_an_old_free_text_quartier_stay_as_it_is() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profileWithQuartier("Hay Mohammadi")));

        service.update(user, quartierRequest("Hay Mohammadi"));

        verify(repository).update(user, null, null, "Hay Mohammadi", null, null, null, false, null, NOW);
    }

    @Test
    void update_does_not_let_an_old_free_text_quartier_be_replaced_by_another_free_text() {
        when(repository.find(user)).thenReturn(Optional.of(profileWithQuartier("Hay Mohammadi")));

        assertValidation(() -> service.update(user, quartierRequest("Hay Hassani")));
    }

    @Test
    void update_clears_the_quartier_when_it_is_sent_empty() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profileWithQuartier("Guéliz")));

        service.update(user, quartierRequest(""));

        verify(repository).update(user, null, null, "", null, null, null, false, null, NOW);
    }

    @Test
    void update_refuses_a_blank_name() {
        assertValidation(() -> service.update(user, request("   ", null, null, null, null)));
    }

    @Test
    void update_refuses_a_photo_that_belongs_to_someone_else() {
        assertValidation(() -> service.update(user,
                request(null, null, PhotoKeys.newKey(UUID.randomUUID()), null, null)));
        assertValidation(() -> service.update(user, request(null, null, "photos/p.jpg", null, null)));
    }

    @Test
    void update_accepts_the_users_own_photo() {
        String key = PhotoKeys.newKey(user);
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, request(null, null, key, null, null));

        verify(repository).update(eq(user), any(), any(), any(), any(), any(), eq(key), eq(false), any(), eq(NOW));
    }

    @Test
    void update_can_remove_the_photo_but_not_while_setting_another() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(true);
        when(repository.find(user)).thenReturn(Optional.of(profile()));

        service.update(user, request(null, null, null, true, null));

        verify(repository).update(user, null, null, null, null, null, null, true, null, NOW);
        assertThatThrownBy(() -> service.update(user, request(null, null, PhotoKeys.newKey(user), true, null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void update_of_an_unknown_account_is_refused() {
        when(repository.update(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.update(user, request("Alice", null, null, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE));
    }
}
