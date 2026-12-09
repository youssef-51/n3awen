package ma.n3awen.core.user.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Anonymisation d'un compte supprimé à sa demande (US-06, loi 09-08). Les lignes restent (dons, réservations,
 * points : l'historique est conservé) mais plus rien ne permet d'identifier la personne.
 */
@Repository
@RequiredArgsConstructor
public class AccountDeletionRepository {

    /** Fichiers à supprimer du stockage une fois la transaction validée. */
    public record Files(String photoKey, String documentKey) {
    }

    private final JdbcClient jdbc;

    /** @return les clés des fichiers de l'utilisateur, vide si le compte n'existe pas */
    public Optional<Files> anonymize(UUID userId, Instant now) {
        Optional<Files> files = jdbc.sql("""
                SELECT u.photo_key, ap.document_key
                FROM users u LEFT JOIN association_profiles ap ON ap.user_id = u.id
                WHERE u.id = :id
                FOR UPDATE OF u
                """)
                .param("id", userId)
                .query((rs, i) -> new Files(rs.getString("photo_key"), rs.getString("document_key")))
                .optional();
        if (files.isEmpty()) {
            return files;
        }

        // L'email est remplacé (et non supprimé : colonne unique et obligatoire) ; l'adresse d'origine redevient libre.
        jdbc.sql("""
                UPDATE users
                SET status = 'DELETED', name = 'Compte supprimé',
                    email = 'deleted-' || CAST(id AS text) || '@deleted.invalid', email_verified = FALSE,
                    phone = NULL, password_hash = '!', quartier = NULL, address = NULL,
                    location = CAST(public.ST_SetSRID(public.ST_MakePoint(0, 0), 4326) AS public.geography),
                    photo_key = NULL, geolocation_consent_at = NULL, blocked_until = NULL, updated_at = :now
                WHERE id = :id
                """)
                .param("id", userId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update();
        jdbc.sql("""
                UPDATE association_profiles
                SET legal_name = 'Association supprimée', registration_number = 'DELETED-' || CAST(user_id AS text),
                    registration_date = NULL, document_key = NULL, manager_name = NULL, manager_phone = NULL,
                    distribution_address = NULL, rejection_reason = NULL
                WHERE user_id = :id
                """)
                .param("id", userId).update();
        jdbc.sql("DELETE FROM refresh_tokens WHERE user_id = :id").param("id", userId).update();
        jdbc.sql("DELETE FROM email_verification_tokens WHERE user_id = :id").param("id", userId).update();
        jdbc.sql("UPDATE reports SET comment = NULL WHERE reporter_id = :id").param("id", userId).update();
        return files;
    }
}
