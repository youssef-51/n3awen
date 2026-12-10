package ma.n3awen.core.gamification.dto;

import java.util.List;

/**
 * Classement mensuel (US-26). scope : « global » ou le nom officiel d'un quartier ; month : AAAA-MM (UTC).
 * entries : le top 10. me : la position de l'appelant, même hors du top 10, null s'il n'a aucun point positif ce mois-ci.
 * quartiers : tous les quartiers de la liste, pour le sélecteur de l'écran.
 */
public record Leaderboard(
        String scope,
        String month,
        List<LeaderboardEntry> entries,
        LeaderboardEntry me,
        List<String> quartiers) {
}
