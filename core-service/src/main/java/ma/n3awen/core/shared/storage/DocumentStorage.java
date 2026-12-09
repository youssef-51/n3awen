package ma.n3awen.core.shared.storage;

import java.time.Duration;

/** Stockage de fichiers privés (justificatifs des associations). Implémentation : MinIO. */
public interface DocumentStorage {

    /** Enregistre le fichier sous la clé donnée et renvoie cette clé. */
    String store(String key, byte[] content, String contentType);

    /** URL signée de lecture, valable la durée donnée (le bucket reste privé). */
    String presignedUrl(String key, Duration validity);

    /** Supprime le fichier (suppression de compte). Sans effet si la clé n'existe pas. */
    void delete(String key);
}
