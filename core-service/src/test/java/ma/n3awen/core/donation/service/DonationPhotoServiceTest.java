package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import ma.n3awen.core.donation.dto.PhotoUploadResponse;
import ma.n3awen.core.donation.model.PhotoKeys;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.storage.PhotoStorage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonationPhotoServiceTest {

    private static final UUID DONOR = UUID.fromString("8e22f72c-99eb-4068-b108-dd8a2a3455b7");

    private final PhotoStorage storage = mock(PhotoStorage.class);
    private final DonationPhotoService service = new DonationPhotoService(storage);

    private static byte[] png(int w, int h) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private void assertInvalidImage(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_IMAGE));
    }

    @Test
    void a_valid_photo_is_stored_as_jpeg_under_the_donors_prefix() throws Exception {
        PhotoUploadResponse response = service.upload(DONOR, png(2000, 1000));

        assertThat(PhotoKeys.isValid(response.photoKey())).isTrue();
        assertThat(response.photoKey()).startsWith("photos/" + DONOR + "/");
        assertThat(response.photoUrl()).isEqualTo("/api/" + response.photoKey());
        var content = ArgumentCaptor.forClass(byte[].class);
        verify(storage).store(eq(response.photoKey()), content.capture(), eq("image/jpeg"));
        assertThat(ImageSanitizer.detect(content.getValue())).isEqualTo(ImageSanitizer.Format.JPEG);
    }

    @Test
    void an_empty_file_is_refused() {
        assertInvalidImage(() -> service.upload(DONOR, new byte[0]));
        assertInvalidImage(() -> service.upload(DONOR, null));
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    void a_file_over_5_mb_is_refused_before_any_decoding() {
        assertInvalidImage(() -> service.upload(DONOR, new byte[DonationPhotoService.MAX_BYTES + 1]));
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    void something_that_is_not_an_image_is_refused_and_nothing_is_stored() {
        assertInvalidImage(() -> service.upload(DONOR, "<script>alert(1)</script>".getBytes()));
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    void reading_serves_only_well_formed_keys() {
        String key = PhotoKeys.newKey(DONOR);
        when(storage.load(key)).thenReturn(Optional.of(new byte[] {1, 2, 3}));

        assertThat(service.read(key)).contains(new byte[] {1, 2, 3});
        assertThat(service.read("photos/p.jpg")).isEmpty();
        assertThat(service.read("../association-documents/x")).isEmpty();
        verify(storage, never()).load("photos/p.jpg");
    }

    @Test
    void a_missing_photo_is_reported_as_absent() {
        String key = PhotoKeys.newKey(DONOR);
        when(storage.load(key)).thenReturn(Optional.empty());

        assertThat(service.read(key)).isEmpty();
    }
}
