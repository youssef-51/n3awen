package ma.n3awen.core.gamification.service;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.dto.Leaderboard;
import ma.n3awen.core.gamification.dto.LeaderboardEntry;
import ma.n3awen.core.gamification.repository.LeaderboardRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-26 : classement mensuel, global ou par quartier pilote. */
@Service
@RequiredArgsConstructor
public class LeaderboardService {

    public static final String GLOBAL = "global";
    public static final int TOP = 10;

    /** Quartiers pilotes du CDC (5.5). */
    public static final List<String> PILOT_QUARTIERS =
            List.of("Guéliz", "Médina", "Daoudiate", "Massira", "Sidi Youssef Ben Ali");

    private final LeaderboardRepository repository;
    private final Clock clock;

    /**
     * @param scope  null ou « global » : tous les quartiers ; sinon un quartier pilote (casse ignorée)
     * @param month  AAAA-MM en UTC, null = mois en cours ; un mois futur est refusé
     * @param userId l'appelant, pour sa position même hors du top 10
     */
    @Transactional(readOnly = true)
    public Leaderboard monthly(String scope, String month, UUID userId) {
        String quartier = quartier(scope);
        YearMonth current = YearMonth.from(clock.instant().atOffset(ZoneOffset.UTC));
        YearMonth wanted = month == null || month.isBlank() ? current : parse(month.trim());
        if (wanted.isAfter(current)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Ce mois n'a pas encore commencé");
        }

        var rows = repository.topAndMe(wanted.atDay(1).atStartOfDay().atOffset(ZoneOffset.UTC),
                wanted.plusMonths(1).atDay(1).atStartOfDay().atOffset(ZoneOffset.UTC), quartier, TOP, userId);
        List<LeaderboardEntry> top = rows.stream().filter(e -> e.rank() <= TOP).toList();
        LeaderboardEntry me = rows.stream().filter(LeaderboardEntry::me).findFirst().orElse(null);
        return new Leaderboard(quartier == null ? GLOBAL : quartier, wanted.toString(), top, me, PILOT_QUARTIERS);
    }

    /** null pour le global ; sinon le nom canonique du quartier pilote. */
    private static String quartier(String scope) {
        if (scope == null || scope.isBlank() || GLOBAL.equalsIgnoreCase(scope.trim())) {
            return null;
        }
        return PILOT_QUARTIERS.stream().filter(q -> q.equalsIgnoreCase(scope.trim())).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_ERROR,
                        "Quartier inconnu : choisir global ou un quartier pilote"));
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Mois attendu au format AAAA-MM");
        }
    }
}
