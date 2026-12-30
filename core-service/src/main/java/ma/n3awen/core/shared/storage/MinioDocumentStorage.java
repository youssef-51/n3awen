package ma.n3awen.core.shared.storage;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Bucket MinIO privé : aucun accès anonyme, les fichiers ne sont lus que par le back-office. */
@Component
public class MinioDocumentStorage implements DocumentStorage {

    /** Région fixe : la signature d'une URL se fait alors sans appeler MinIO (qui n'est pas joignable depuis l'extérieur). */
    static final String REGION = "us-east-1";

    private final MinioClient client;
    /** Sert uniquement à signer les liens donnés au navigateur : son adresse est celle que le navigateur peut atteindre. */
    private final MinioClient signingClient;
    private final String bucket;
    private volatile boolean bucketReady;

    public MinioDocumentStorage(@Value("${n3awen.minio.endpoint}") String endpoint,
                                @Value("${n3awen.minio.access-key}") String accessKey,
                                @Value("${n3awen.minio.secret-key}") String secretKey,
                                @Value("${n3awen.minio.documents-bucket}") String bucket,
                                @Value("${n3awen.minio.public-endpoint}") String publicEndpoint) {
        this.client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        // La signature inclut l'hôte : le lien doit être signé avec l'adresse publique (http://localhost:9000 en local,
        // https://files.<domaine> en production), pas avec le nom interne Docker « minio:9000 ».
        this.signingClient = MinioClient.builder().endpoint(publicEndpoint).credentials(accessKey, secretKey)
                .region(REGION).build();
        this.bucket = bucket;
    }

    @Override
    public String store(String key, byte[] content, String contentType) {
        try {
            ensureBucket();
            client.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .stream(new ByteArrayInputStream(content), content.length, -1)
                    .contentType(contentType)
                    .build());
            return key;
        } catch (Exception e) {
            throw new IllegalStateException("Impossible d'enregistrer le document dans MinIO", e);
        }
    }

    @Override
    public String presignedUrl(String key, Duration validity) {
        try {
            return signingClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucket)
                    .object(key)
                    .expiry((int) validity.toSeconds())
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de signer l'URL du document", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de supprimer le document dans MinIO", e);
        }
    }

    private void ensureBucket() throws Exception {
        if (!bucketReady) {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            bucketReady = true;
        }
    }
}
