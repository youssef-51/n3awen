package ma.n3awen.core.shared.storage;

/** Stockage de fichiers privés (justificatifs des associations). Implémentation : MinIO. */
public interface DocumentStorage {

    /** Enregistre le fichier sous la clé donnée et renvoie cette clé. */
    String store(String key, byte[] content, String contentType);
}
