package ma.n3awen.core.donation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageSanitizerTest {

    private static byte[] image(int w, int h, int type, String format) throws Exception {
        BufferedImage img = new BufferedImage(w, h, type);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private static BufferedImage read(byte[] jpeg) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(jpeg));
    }

    /** Insère un segment APP1 « Exif » (avec une fausse position GPS) juste après le SOI d'un JPEG. */
    private static byte[] withExif(byte[] jpeg) {
        byte[] payload = "Exif\0\0GPS:31.63,-8.00".getBytes(StandardCharsets.ISO_8859_1);
        int len = payload.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write(len >> 8);
        out.write(len & 0xFF);
        out.write(payload, 0, payload.length);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    @Test
    void the_format_is_recognised_by_content_not_by_name() {
        assertThat(ImageSanitizer.detect(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0})).isEqualTo(ImageSanitizer.Format.JPEG);
        assertThat(ImageSanitizer.detect(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .isEqualTo(ImageSanitizer.Format.PNG);
        assertThat(ImageSanitizer.detect("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1)))
                .isEqualTo(ImageSanitizer.Format.WEBP);
        assertThat(ImageSanitizer.detect("<html>photo.jpg</html>".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(ImageSanitizer.detect(new byte[0])).isNull();
    }

    @Test
    void a_large_jpeg_is_reduced_to_1280_pixels_on_its_longest_side() throws Exception {
        byte[] out = ImageSanitizer.toCleanJpeg(image(3000, 2000, BufferedImage.TYPE_INT_RGB, "jpg"));

        BufferedImage result = read(out);
        assertThat(ImageSanitizer.detect(out)).isEqualTo(ImageSanitizer.Format.JPEG);
        assertThat(result.getWidth()).isEqualTo(1280);
        assertThat(result.getHeight()).isEqualTo(853);
    }

    @Test
    void a_small_image_is_not_enlarged() throws Exception {
        BufferedImage result = read(ImageSanitizer.toCleanJpeg(image(400, 300, BufferedImage.TYPE_INT_RGB, "png")));

        assertThat(result.getWidth()).isEqualTo(400);
        assertThat(result.getHeight()).isEqualTo(300);
    }

    @Test
    void a_png_with_transparency_becomes_a_jpeg_on_a_white_background() throws Exception {
        BufferedImage transparent = new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(transparent, "png", png);

        byte[] out = ImageSanitizer.toCleanJpeg(png.toByteArray());

        assertThat(ImageSanitizer.detect(out)).isEqualTo(ImageSanitizer.Format.JPEG);
        int rgb = read(out).getRGB(25, 25);
        assertThat((rgb >> 16) & 0xFF).isGreaterThan(240);
        assertThat((rgb >> 8) & 0xFF).isGreaterThan(240);
        assertThat(rgb & 0xFF).isGreaterThan(240);
    }

    @Test
    void exif_metadata_does_not_survive() throws Exception {
        byte[] original = withExif(image(200, 100, BufferedImage.TYPE_INT_RGB, "jpg"));
        assertThat(contains(original, "GPS:31.63")).as("le fichier de départ contient bien l'EXIF").isTrue();

        byte[] out = ImageSanitizer.toCleanJpeg(original);

        assertThat(contains(out, "Exif")).isFalse();
        assertThat(contains(out, "GPS:31.63")).isFalse();
        assertThat(read(out).getWidth()).isEqualTo(200);
    }

    @Test
    void a_text_file_renamed_jpg_is_refused() {
        assertThatThrownBy(() -> ImageSanitizer.toCleanJpeg("ceci n'est pas une image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_file_with_image_magic_bytes_but_garbage_content_is_refused() {
        byte[] fakePng = new byte[200];
        byte[] magic = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(magic, 0, fakePng, 0, magic.length);
        byte[] fakeJpeg = new byte[200];
        fakeJpeg[0] = (byte) 0xFF;
        fakeJpeg[1] = (byte) 0xD8;
        fakeJpeg[2] = (byte) 0xFF;
        byte[] fakeWebp = ("RIFF\0\0\0\0WEBP" + "x".repeat(50)).getBytes(StandardCharsets.ISO_8859_1);

        assertThatThrownBy(() -> ImageSanitizer.toCleanJpeg(fakePng)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ImageSanitizer.toCleanJpeg(fakeJpeg)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ImageSanitizer.toCleanJpeg(fakeWebp)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_gif_is_refused_even_though_the_jdk_can_read_it() throws Exception {
        ByteArrayOutputStream gif = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "gif", gif);

        assertThatThrownBy(() -> ImageSanitizer.toCleanJpeg(gif.toByteArray())).isInstanceOf(IllegalArgumentException.class);
    }
}
