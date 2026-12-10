package ma.n3awen.core.gamification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.gamification.dto.LeaderboardEntry;
import ma.n3awen.core.gamification.repository.LeaderboardRepository;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.shared.geo.Quartiers;
import org.junit.jupiter.api.Test;

class LeaderboardServiceTest {

    private final LeaderboardRepository repository = mock(LeaderboardRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);
    private final LeaderboardService service = new LeaderboardService(repository, clock);

    private final UUID user = UUID.randomUUID();

    private static OffsetDateTime utc(String instant) {
        return Instant.parse(instant).atOffset(ZoneOffset.UTC);
    }

    private static LeaderboardEntry entry(int rank, String name, int points, boolean me) {
        return new LeaderboardEntry(rank, name, "Guéliz", "DONOR", points, me);
    }

    @Test
    void by_default_the_current_month_all_quartiers() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of(entry(1, "A", 90, false)));

        var board = service.monthly(null, null, user);

        verify(repository).topAndMe(utc("2026-12-01T00:00:00Z"), utc("2027-01-01T00:00:00Z"), null, 10, user);
        assertThat(board.scope()).isEqualTo("global");
        assertThat(board.month()).isEqualTo("2026-12");
        assertThat(board.entries()).hasSize(1);
        assertThat(board.quartiers()).isEqualTo(Quartiers.ALL);
    }

    @Test
    void a_quartier_is_matched_ignoring_case_and_accents_and_returned_with_its_canonical_name() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of());

        var board = service.monthly("  guéliz ", "2026-11", user);

        verify(repository).topAndMe(utc("2026-11-01T00:00:00Z"), utc("2026-12-01T00:00:00Z"), "Guéliz", 10, user);
        assertThat(board.scope()).isEqualTo("Guéliz");
        assertThat(board.month()).isEqualTo("2026-11");
    }

    @Test
    void every_quartier_of_the_list_has_its_ranking_not_only_the_pilots() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of());

        for (String quartier : Quartiers.ALL) {
            assertThat(service.monthly(quartier, null, user).scope()).isEqualTo(quartier);
        }
        assertThat(service.monthly("agdal", null, user).scope()).isEqualTo("Agdal");
        assertThat(service.monthly("gueliz", null, user).scope()).isEqualTo("Guéliz");
    }

    @Test
    void the_word_global_means_every_quartier_whatever_its_case() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of());

        assertThat(service.monthly("GLOBAL", null, user).scope()).isEqualTo("global");
        verify(repository).topAndMe(any(), any(), eq(null), anyInt(), any());
    }

    @Test
    void the_caller_is_returned_apart_even_when_ranked_below_the_top_10() {
        var me = entry(14, "Moi", 12, true);
        when(repository.topAndMe(any(), any(), any(), anyInt(), any()))
                .thenReturn(List.of(entry(1, "A", 90, false), entry(10, "J", 20, false), me));

        var board = service.monthly(null, null, user);

        assertThat(board.entries()).extracting(LeaderboardEntry::rank).containsExactly(1, 10);
        assertThat(board.me()).isEqualTo(me);
    }

    @Test
    void a_caller_inside_the_top_10_is_both_in_the_list_and_in_me() {
        var me = entry(2, "Moi", 80, true);
        when(repository.topAndMe(any(), any(), any(), anyInt(), any()))
                .thenReturn(List.of(entry(1, "A", 90, false), me));

        var board = service.monthly(null, null, user);

        assertThat(board.entries()).hasSize(2);
        assertThat(board.me()).isEqualTo(me);
    }

    @Test
    void a_caller_without_points_this_month_has_no_position() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of(entry(1, "A", 90, false)));

        assertThat(service.monthly(null, null, user).me()).isNull();
    }

    @Test
    void an_unknown_quartier_is_rejected() {
        assertThatThrownBy(() -> service.monthly("Agdal", null, user))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verify(repository, never()).topAndMe(any(), any(), any(), anyInt(), any());
    }

    @Test
    void a_malformed_or_future_month_is_rejected() {
        assertThatThrownBy(() -> service.monthly(null, "décembre", user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.monthly(null, "2026-13", user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.monthly(null, "2027-01", user)).isInstanceOf(BusinessException.class);
        verify(repository, never()).topAndMe(any(), any(), any(), anyInt(), any());
    }

    @Test
    void past_months_stay_available() {
        when(repository.topAndMe(any(), any(), any(), anyInt(), any())).thenReturn(List.of());

        assertThat(service.monthly(null, "2026-01", user).month()).isEqualTo("2026-01");
    }
}
