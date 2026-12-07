package ma.n3awen.core.stats.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.service.NoShowService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.stats.dto.StatsDtos.AdminStats;
import ma.n3awen.core.stats.dto.StatsDtos.DayStats;
import ma.n3awen.core.stats.dto.StatsDtos.MonthlyKg;
import ma.n3awen.core.stats.dto.StatsDtos.MyStats;
import ma.n3awen.core.stats.dto.StatsDtos.PublicImpact;
import ma.n3awen.core.stats.repository.StatsRepository;
import ma.n3awen.core.stats.repository.StatsRepository.Totals;
import ma.n3awen.core.user.model.UserType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-27 : indicateurs d'impact du donateur, de l'association, de l'admin et de la page d'accueil. */
@Service
@RequiredArgsConstructor
public class StatsService {

    static final int MONTHS_SHOWN = 6;
    static final int DEFAULT_DAYS = 30;
    static final int MAX_DAYS = 366;
    static final int TOP_DONORS = 5;

    private final StatsRepository stats;
    private final ImpactCalculator impact;
    private final N3awenProperties properties;
    private final NoShowService noShowService;
    private final Clock clock;

    /** Un DONOR est compté du côté don, une ASSOCIATION du côté réservation collectée. */
    @Transactional(readOnly = true)
    public MyStats mine(UUID userId, UserType type) {
        boolean donorSide = type == UserType.DONOR;
        Instant now = clock.instant();
        Totals totals = stats.collectedTotals(userId, donorSide);

        YearMonth current = YearMonth.from(now.atOffset(ZoneOffset.UTC));
        YearMonth first = current.minusMonths(MONTHS_SHOWN - 1L);
        Map<String, BigDecimal> perMonth = stats.monthlyKg(userId, donorSide,
                first.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        List<MonthlyKg> months = new ArrayList<>();
        for (YearMonth m = first; !m.isAfter(current); m = m.plusMonths(1)) {
            months.add(new MonthlyKg(m.toString(), perMonth.getOrDefault(m.toString(), BigDecimal.ZERO)));
        }

        // Même compteur que la pénalité (N3W-28) : remis à zéro à chaque pénalité, pas seulement une fenêtre de 30 jours
        int noShows = donorSide ? 0 : noShowService.currentCount(userId, now);
        return new MyStats(stats.points(userId), totals.kg(), totals.count(), impact.meals(totals.kg()),
                impact.co2Kg(totals.kg()), stats.badges(userId), noShows, properties.penalty().noShowThreshold(),
                months);
    }

    /** from et to inclus ; par défaut les 30 derniers jours (aujourd'hui compris). */
    @Transactional(readOnly = true)
    public AdminStats platform(LocalDate from, LocalDate to) {
        LocalDate today = clock.instant().atOffset(ZoneOffset.UTC).toLocalDate();
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(DEFAULT_DAYS - 1L) : from;
        if (start.isAfter(end)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "from doit précéder to");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Période limitée à " + MAX_DAYS + " jours");
        }
        Instant lower = start.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant upper = end.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        Totals collected = stats.collectedBetween(lower, upper);
        var outcomes = stats.reservationOutcomes(lower, upper);
        int finished = outcomes.collected() + outcomes.released();

        Map<LocalDate, Integer> donations = stats.donationsPerDay(lower, upper);
        Map<LocalDate, BigDecimal> kg = stats.collectedKgPerDay(lower, upper);
        List<DayStats> perDay = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            perDay.add(new DayStats(d, donations.getOrDefault(d, 0), kg.getOrDefault(d, BigDecimal.ZERO)));
        }

        return new AdminStats(start, end, stats.donationsCreatedBetween(lower, upper), collected.count(),
                collected.kg(), impact.meals(collected.kg()), impact.co2Kg(collected.kg()),
                stats.activeUsersBetween(lower, upper),
                finished == 0 ? null : (double) outcomes.collected() / finished,
                stats.averageMinutesToCollect(lower, upper),
                stats.pendingAssociations(), stats.openReports(), perDay, stats.topDonors(lower, upper, TOP_DONORS));
    }

    /** Compteurs cumulés depuis le début, sans aucune donnée personnelle. */
    @Transactional(readOnly = true)
    public PublicImpact publicImpact() {
        Totals all = stats.collectedBetween(Instant.EPOCH, clock.instant().plus(1, ChronoUnit.DAYS));
        return new PublicImpact(all.kg(), impact.meals(all.kg()), impact.co2Kg(all.kg()), all.count());
    }
}
