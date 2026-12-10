package ma.n3awen.core.gamification.dto;

/**
 * Une ligne du classement : rang (ex æquo = même rang), nom public, quartier, type (DONOR ou ASSOCIATION),
 * points gagnés dans le mois et, pour l'appelant, {@code me = true}. Ni email ni téléphone.
 */
public record LeaderboardEntry(int rank, String name, String quartier, String type, int points, boolean me) {
}
