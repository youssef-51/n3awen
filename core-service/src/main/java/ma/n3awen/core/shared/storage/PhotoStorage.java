package ma.n3awen.core.shared.storage;

import java.util.Optional;

/** Stockage des photos de dons (bucket "donation-photos"). Implémentation : MinIO. */
public interface PhotoStorage {

    void store(String key, byte[] content, String contentType);

    Optional<byte[]> load(String key);

    /** Supprime la photo (suppression de compte). Sans effet si la clé n'existe pas. */
    void delete(String key);
}
