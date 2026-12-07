package ma.n3awen.core.reservation.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Jeton signé du QR code de collecte (N3W-25, CDC 6.3) : « {reservationId}.{signature} ».
 * La signature HMAC-SHA256 couvre la réservation, son échéance et le hash du code de collecte : le jeton n'est donc
 * valable que pour cette réservation, tant qu'elle est ACTIVE (l'état est contrôlé à la collecte, ce qui le rend à
 * usage unique) et il ne peut pas être fabriqué sans la clé du serveur. Il ne contient pas le code lui-même.
 */
@Service
public class QrTokenService {

    static final int MIN_SECRET_LENGTH = 32;
    private static final String ALGORITHM = "HmacSHA256";

    private final byte[] secret;

    public QrTokenService(@Value("${n3awen.reservation.qr-secret:}") String secret) {
        if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("n3awen.reservation.qr-secret doit faire au moins "
                    + MIN_SECRET_LENGTH + " caractères (variable QR_SECRET)");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    /** Jeton de la réservation, calculé à partir de ce que la base contient : le même appel donne le même jeton. */
    public String issue(UUID reservationId, Instant expiresAt, String pickupCodeHash) {
        return reservationId + "." + sign(reservationId, expiresAt, pickupCodeHash);
    }

    /** Compare en temps constant : le temps de réponse ne renseigne pas sur le début d'un jeton deviné. */
    public boolean verify(UUID reservationId, Instant expiresAt, String pickupCodeHash, String presented) {
        if (presented == null) {
            return false;
        }
        byte[] expected = issue(reservationId, expiresAt, pickupCodeHash).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, presented.getBytes(StandardCharsets.UTF_8));
    }

    private String sign(UUID reservationId, Instant expiresAt, String pickupCodeHash) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            // Séparateur « | » : aucun des champs n'en contient, deux jeux de valeurs distincts ne se confondent pas
            byte[] signature = mac.doFinal(("qr1|" + reservationId + "|" + expiresAt + "|" + pickupCodeHash)
                    .getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }
}
