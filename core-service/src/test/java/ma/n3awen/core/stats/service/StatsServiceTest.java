package ma.n3awen.core.stats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.n3awen.core.reservation.service.NoShowService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.exception.BusinessException;
import ma.n3awen.core.shared.exception.ErrorCode;
import ma.n3awen.core.stats.dto.StatsDtos;
import ma.n3awen.core.stats.dto.StatsDtos.TopDonor;
import ma.n3awen.core.stats.repository.StatsRepository;
import ma.n3awen.core.stats.repository.StatsRepository.Outcomes;
import ma.n3awen.core.stats.repository.StatsRepository.Totals;
import ma.n3awen.core.user.model.UserType;
import org.junit.jupiter.api.Test;

class StatsServiceTest {

    private final StatsRepository repository = mock(StatsRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);
    private final N3awenProperties props = new N3awenProperties(null, null, null, null,
            new N3awenProperties.Impact(new BigDecimal("2"), new BigDecimal("2.5")), null,
            new N3awenProperties.Penalty(3, Duration.ofDays(30), 20, Duration.ofHours(24), 3, Duration.ofDays(90)));
    private final NoShowService noShows = mock(NoShowService.class);
    private final StatsService service = new StatsService(repository, new ImpactCalculator(props), props, noShows,
            clock);

    private final UUID user = UUID.randomUUID();

    @Test
    void a_donor_sees_his_collected_donations_with_the_impact_formula_and_six_months() {
        when(repository.collectedTotals(user, true)).thenReturn(new Totals(new BigDecimal("5.00"), 1));
        when(repository.monthlyKg(any(), any(Boolean.class), any())).thenReturn(
                Map.of("2026-11", new BigDecimal("2.00"), "2026-12", new BigDecimal("3.00")));
        when(repository.points(user)).thenReturn(50);
        when(repository.badges(user)).thenReturn(List.of("HERO"));

        var stats = service.mine(user, UserType.DONOR);

        assertThat(stats.totalKg()).isEqualByComparingTo("5");
        assertThat(stats.donationsCount()).isEqualTo(1);
        assertThat(stats.mealsEstimate()).isEqualTo(10);
        assertThat(stats.co2SavedKg()).isEqualByComparingTo("12.5");
        assertThat(stats.points()).isEqualTo(50);
        assertThat(stats.badges()).containsExactly("HERO");
        assertThat(stats.monthlyKg()).extracting("month")
                .containsExactly("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12");
        assertThat(stats.monthlyKg().get(0).kg()).isEqualByComparingTo("0");
        assertThat(stats.monthlyKg().get(4).kg()).isEqualByComparingTo("2");
        assertThat(stats.monthlyKg().get(5).kg()).isEqualByComparingTo("3");
        verify(noShows, never()).currentCount(any(), any());
        assertThat(stats.noShowCount()).isZero();
    }

    @Test
    void the_month_window_starts_on_the_first_day_five_months_back() {
        when(repository.collectedTotals(user, true)).thenReturn(new Totals(BigDecimal.ZERO, 0));
        when(repository.monthlyKg(any(), any(Boolean.class), any())).thenReturn(Map.of());

        service.mine(user, UserType.DONOR);

        verify(repository).monthlyKg(user, true, Instant.parse("2026-07-01T00:00:00Z"));
    }

    @Test
    void an_association_is_counted_on_the_collecting_side_with_its_no_shows_since_the_last_penalty() {
        when(repository.collectedTotals(user, false)).thenReturn(new Totals(new BigDecimal("12.50"), 3));
        when(repository.monthlyKg(any(), any(Boolean.class), any())).thenReturn(Map.of());
        when(noShows.currentCount(user, Instant.parse("2026-12-15T10:00:00Z"))).thenReturn(2);

        var stats = service.mine(user, UserType.ASSOCIATION);

        assertThat(stats.donationsCount()).isEqualTo(3);
        assertThat(stats.mealsEstimate()).isEqualTo(25);
        assertThat(stats.noShowCount()).isEqualTo(2);
        assertThat(stats.noShowLimit()).as("seuil de pénalité, pour afficher « 2/3 »").isEqualTo(3);
    }

    @Test
    void a_new_user_gets_zeros_and_six_empty_months() {
        when(repository.collectedTotals(user, true)).thenReturn(new Totals(BigDecimal.ZERO, 0));
        when(repository.monthlyKg(any(), any(Boolean.class), any())).thenReturn(Map.of());

        var stats = service.mine(user, UserType.DONOR);

        assertThat(stats.totalKg()).isEqualByComparingTo("0");
        assertThat(stats.mealsEstimate()).isZero();
        assertThat(stats.badges()).isEmpty();
        assertThat(stats.monthlyKg()).hasSize(6).allSatisfy(m -> assertThat(m.kg()).isEqualByComparingTo("0"));
    }

    private void stubPlatform(Outcomes outcomes) {
        when(repository.collectedBetween(any(), any())).thenReturn(new Totals(new BigDecimal("8.00"), 2));
        when(repository.reservationOutcomes(any(), any())).thenReturn(outcomes);
        when(repository.donationsPerDay(any(), any())).thenReturn(Map.of(LocalDate.parse("2026-12-14"), 3));
        when(repository.collectedKgPerDay(any(), any())).thenReturn(Map.of(LocalDate.parse("2026-12-15"), new BigDecimal("8.00")));
        when(repository.topDonors(any(), any(), anyInt())).thenReturn(List.of(new TopDonor("Alice", new BigDecimal("8.00"), 2)));
    }

    @Test
    void activity_per_quartier_merges_spelling_variants_and_ranks_the_busiest_first() {
        stubPlatform(new Outcomes(3, 1));
        when(repository.donationsPerQuartier(any(), any())).thenReturn(List.of(
                new StatsRepository.QuartierCount("Médina", 2),
                new StatsRepository.QuartierCount("Guéliz", 3),
                new StatsRepository.QuartierCount("gueliz", 1),   // ancienne saisie libre : même quartier
                new StatsRepository.QuartierCount(null, 4),
                new StatsRepository.QuartierCount("  ", 1),       // vide : comme sans quartier
                new StatsRepository.QuartierCount("Hay Mohammadi", 1)));
        when(repository.collectedKgPerQuartier(any(), any())).thenReturn(List.of(
                new StatsRepository.QuartierKg("Guéliz", new BigDecimal("6.50")),
                new StatsRepository.QuartierKg("GUELIZ", new BigDecimal("1.50")),
                new StatsRepository.QuartierKg("Agdal", new BigDecimal("2.00")))); // collecté mais aucun don publié

        var rows = service.platform(null, null).perQuartier();

        // « sans quartier » (null + vide) = 5 dons : le plus actif ici, il passe donc devant
        assertThat(rows).extracting("quartier", "donations")
                .containsExactly(
                        tuple(null, 5),
                        tuple("Guéliz", 4),
                        tuple("Médina", 2),
                        tuple("Hay Mohammadi", 1),
                        tuple("Agdal", 0));
        assertThat(rows.stream().filter(r -> "Guéliz".equals(r.quartier())).findFirst().orElseThrow().kg())
                .isEqualByComparingTo("8.00");
    }

    @Test
    void activity_per_quartier_is_empty_without_any_donation() {
        stubPlatform(new Outcomes(0, 0));

        assertThat(service.platform(null, null).perQuartier()).isEmpty();
    }

    @Test
    void the_admin_range_defaults_to_the_last_30_days_with_one_entry_per_day() {
        stubPlatform(new Outcomes(3, 1));

        var stats = service.platform(null, null);

        assertThat(stats.from()).isEqualTo(LocalDate.parse("2026-11-16"));
        assertThat(stats.to()).isEqualTo(LocalDate.parse("2026-12-15"));
        assertThat(stats.perDay()).hasSize(30);
        assertThat(stats.perDay().get(28).date()).isEqualTo(LocalDate.parse("2026-12-14"));
        assertThat(stats.perDay().get(28).donations()).isEqualTo(3);
        assertThat(stats.perDay().get(29).kg()).isEqualByComparingTo("8");
        assertThat(stats.perDay().get(0).donations()).isZero();
        assertThat(stats.collectionRate()).isEqualTo(0.75);
        assertThat(stats.mealsEstimate()).isEqualTo(16);
        assertThat(stats.co2SavedKg()).isEqualByComparingTo("20.0");
        assertThat(stats.topDonors()).hasSize(1);
        verify(repository).collectedBetween(Instant.parse("2026-11-16T00:00:00Z"), Instant.parse("2026-12-16T00:00:00Z"));
    }

    @Test
    void without_finished_reservations_there_is_no_collection_rate() {
        stubPlatform(new Outcomes(0, 0));

        assertThat(service.platform(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-15")).collectionRate()).isNull();
    }

    @Test
    void an_inverted_or_too_long_range_is_refused() {
        assertThatThrownBy(() -> service.platform(LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-01")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        assertThatThrownBy(() -> service.platform(LocalDate.parse("2025-01-01"), LocalDate.parse("2026-12-01")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    @Test
    void a_single_day_is_a_valid_range() {
        stubPlatform(new Outcomes(1, 0));

        var stats = service.platform(LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-15"));

        assertThat(stats.perDay()).hasSize(1);
    }

    @Test
    void the_public_impact_has_totals_only() {
        when(repository.collectedBetween(any(), any())).thenReturn(new Totals(new BigDecimal("1000.00"), 240));

        var impact = service.publicImpact();

        assertThat(impact.totalKg()).isEqualByComparingTo("1000");
        assertThat(impact.mealsEstimate()).isEqualTo(2000);
        assertThat(impact.co2SavedKg()).isEqualByComparingTo("2500.0");
        assertThat(impact.donationsCount()).isEqualTo(240);
    }

    @Test
    void the_latest_donations_show_the_official_quartier_and_nothing_personal() {
        Instant created = Instant.parse("2026-12-10T10:00:00Z");
        when(repository.latestPublicDonations(3)).thenReturn(List.of(
                new StatsRepository.LatestDonation("Pain du jour", "PAIN", "gueliz", created),
                new StatsRepository.LatestDonation("Plat", "PLAT", "  ", created),
                new StatsRepository.LatestDonation("Fruits", "FRUIT", "Hay Mohammadi", created)));

        var donations = service.latestDonations();

        assertThat(donations).extracting(StatsDtos.PublicDonation::quartier)
                .containsExactly("Guéliz", null, "Hay Mohammadi");
        assertThat(donations.getFirst()).isEqualTo(new StatsDtos.PublicDonation("Pain du jour", "PAIN", "Guéliz", created));
        assertThat(StatsDtos.PublicDonation.class.getRecordComponents()).extracting(c -> c.getName())
                .containsExactly("title", "type", "quartier", "createdAt");
    }

    @Test
    void the_latest_donations_are_empty_when_nothing_was_published() {
        when(repository.latestPublicDonations(3)).thenReturn(List.of());

        assertThat(service.latestDonations()).isEmpty();
    }
}
