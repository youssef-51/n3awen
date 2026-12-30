package ma.n3awen.core.shared.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Le lien d'un récépissé est ouvert par le navigateur : il ne doit jamais contenir le nom interne Docker. */
class MinioDocumentStorageTest {

    @Test
    void le_lien_signe_utilise_l_adresse_publique() {
        var storage = new MinioDocumentStorage("http://minio:9000", "n3awen", "secret-de-test-8", "association-documents",
                "https://files.n3awen.ma");

        String url = storage.presignedUrl("verification/a/b.pdf", Duration.ofMinutes(5));

        assertThat(url).startsWith("https://files.n3awen.ma/association-documents/verification/a/b.pdf?");
        assertThat(url).contains("X-Amz-Signature=").doesNotContain("minio:9000");
    }
}
