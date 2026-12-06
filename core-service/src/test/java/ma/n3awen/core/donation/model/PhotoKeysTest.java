package ma.n3awen.core.donation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;

class PhotoKeysTest {

    private static final UUID DONOR = UUID.fromString("8e22f72c-99eb-4068-b108-dd8a2a3455b7");

    @Test
    void a_new_key_is_valid_and_belongs_to_the_donor() {
        String key = PhotoKeys.newKey(DONOR);

        assertThat(PhotoKeys.isValid(key)).isTrue();
        assertThat(key).startsWith("photos/" + DONOR + "/").endsWith(".jpg");
        assertThatCode(() -> PhotoKeys.requireOwned(DONOR, key)).doesNotThrowAnyException();
    }

    @Test
    void no_photo_is_accepted() {
        assertThatCode(() -> PhotoKeys.requireOwned(DONOR, null)).doesNotThrowAnyException();
        assertThat(PhotoKeys.urlOf(null)).isNull();
        assertThat(PhotoKeys.urlOf(" ")).isNull();
    }

    @Test
    void another_donors_key_is_refused() {
        String key = PhotoKeys.newKey(UUID.randomUUID());

        assertThatThrownBy(() -> PhotoKeys.requireOwned(DONOR, key))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    @Test
    void free_form_keys_are_refused() {
        assertThat(PhotoKeys.isValid("photos/p.jpg")).isFalse();
        assertThat(PhotoKeys.isValid("../secret")).isFalse();
        assertThat(PhotoKeys.isValid("photos/" + DONOR + "/../x.jpg")).isFalse();
        assertThat(PhotoKeys.isValid("association-documents/" + DONOR + "/" + UUID.randomUUID() + ".jpg")).isFalse();
        assertThatThrownBy(() -> PhotoKeys.requireOwned(DONOR, "photos/p.jpg")).isInstanceOf(BusinessException.class);
    }

    @Test
    void the_public_url_is_the_key_under_api() {
        String key = PhotoKeys.newKey(DONOR);

        assertThat(PhotoKeys.urlOf(key)).isEqualTo("/api/" + key);
    }
}
