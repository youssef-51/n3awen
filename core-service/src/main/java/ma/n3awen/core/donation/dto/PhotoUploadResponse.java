package ma.n3awen.core.donation.dto;

/** photoKey : à renvoyer dans POST /api/donations ou PUT /api/donations/{id} ; photoUrl : pour l'aperçu. */
public record PhotoUploadResponse(String photoKey, String photoUrl) {
}
