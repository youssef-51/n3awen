package ma.n3awen.core.stats.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Réponses des statistiques d'impact (US-27). */
public final class StatsDtos {

    public record MonthlyKg(String month, BigDecimal kg) {
    }

    /**
     * Impact personnel d'un donateur ou d'une association.
     * points et badges viennent du compte (N3W-34 les alimentera). noShowCount ne concerne que les associations :
     * non-collectes depuis la dernière pénalité (30 jours au plus), noShowLimit est le seuil de pénalité (3).
     * À noShowLimit − 1, l'application avertit avant chaque réservation.
     */
    public record MyStats(
            int points,
            BigDecimal totalKg,
            int donationsCount,
            int mealsEstimate,
            BigDecimal co2SavedKg,
            List<String> badges,
            int noShowCount,
            int noShowLimit,
            List<MonthlyKg> monthlyKg) {
    }

    public record DayStats(LocalDate date, int donations, BigDecimal kg) {
    }

    /**
     * Activité d'un quartier (celui du donateur) sur la période : dons publiés et kilos collectés. quartier null =
     * donateurs sans quartier. Aucune donnée personnelle.
     */
    public record QuartierStats(String quartier, int donations, BigDecimal kg) {
    }

    public record TopDonor(String name, BigDecimal kg, int donationsCount) {
    }

    /**
     * Statistiques de la plateforme sur [from, to] (jours inclus, UTC).
     * collectionRate : réservations collectées sur réservations terminées (collectées + libérées faute de collecte),
     * entre 0 et 1, null s'il n'y en a aucune. Cible du CDC : plus de 70 %.
     * perQuartier : activité par quartier du donateur, du plus actif au moins actif (N3W-69).
     */
    public record AdminStats(
            LocalDate from,
            LocalDate to,
            int donationsCount,
            int collectedCount,
            BigDecimal totalKg,
            int mealsEstimate,
            BigDecimal co2SavedKg,
            int activeUsers,
            Double collectionRate,
            Double averageReservationToCollectMinutes,
            int pendingAssociations,
            int openReports,
            List<DayStats> perDay,
            List<TopDonor> topDonors,
            List<QuartierStats> perQuartier) {
    }

    public record PublicImpact(BigDecimal totalKg, int mealsEstimate, BigDecimal co2SavedKg, int donationsCount) {
    }

    /**
     * Un des derniers dons, pour la page d'accueil publique (N3W-62). Volontairement minimal : ni donateur, ni adresse,
     * ni position, ni photo, ni identifiant. quartier est celui du donateur (null s'il n'en a pas).
     */
    public record PublicDonation(String title, String type, String quartier, Instant createdAt) {
    }

    private StatsDtos() {
    }
}
