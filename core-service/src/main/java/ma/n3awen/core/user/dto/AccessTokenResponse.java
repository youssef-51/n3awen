package ma.n3awen.core.user.dto;

/**
 * Corps des réponses qui ouvrent une session (connexion, renouvellement, changement de mot de passe).
 * Le refresh token n'y figure jamais : il voyage dans un cookie HttpOnly, illisible par le JavaScript de la page.
 */
public record AccessTokenResponse(String accessToken, long expiresInSeconds, String role, String status) {

    public static AccessTokenResponse of(TokenResponse session) {
        return new AccessTokenResponse(session.accessToken(), session.expiresInSeconds(), session.role(), session.status());
    }
}
