package ma.n3awen.core.gamification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import ma.n3awen.core.gamification.model.PointReason;
import ma.n3awen.core.gamification.dto.BadgeAward;
import ma.n3awen.core.gamification.repository.PointsRepository;
import ma.n3awen.core.shared.event.GamificationEvents.BadgeEarned;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import java.util.List;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

class PointsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private final PointsRepository repository = mock(PointsRepository.class);
    private final OutboxService outbox = mock(OutboxService.class);
    private final PointsService service = new PointsService(repository, outbox);

    private final UUID donor = UUID.randomUUID();
    private final UUID association = UUID.randomUUID();
    private final UUID donation = UUID.randomUUID();

    @Test
    void a_5_kg_collection_credits_50_points_to_the_donor_and_25_to_the_association() {
        var weight = new BigDecimal("5");

        var credited = service.creditCollection(donor, association, donation, weight, NOW);

        assertThat(credited.donor()).isEqualTo(50);
        assertThat(credited.association()).isEqualTo(25);
        var at = NOW.atOffset(ZoneOffset.UTC);
        var order = inOrder(repository);
        order.verify(repository).credit(donor, 50, PointReason.COLLECTED_DONOR, donation, weight, at);
        order.verify(repository).credit(association, 25, PointReason.COLLECTED_ASSOCIATION, donation, weight, at);
        // Les badges sont attribués une fois les deux totaux de kilos à jour
        order.verify(repository).awardBadges(donor, at);
        order.verify(repository).awardBadges(association, at);
        order.verifyNoMoreInteractions();
    }

    @Test
    void every_badge_earned_by_a_collection_is_announced_to_its_owner() {
        var at = NOW.atOffset(ZoneOffset.UTC);
        when(repository.awardBadges(donor, at)).thenReturn(List.of(
                new BadgeAward("HERO", "Héros Anti-Gaspillage", 100), new BadgeAward("LEGEND", "Légende", 500)));

        service.creditCollection(donor, association, donation, new BigDecimal("600"), NOW);

        verify(outbox).publish(eq(Topics.BADGE_EARNED), eq(donor),
                eq(new BadgeEarned(donor, "HERO", "Héros Anti-Gaspillage", 100)));
        verify(outbox).publish(eq(Topics.BADGE_EARNED), eq(donor),
                eq(new BadgeEarned(donor, "LEGEND", "Légende", 500)));
        verify(outbox, org.mockito.Mockito.times(2)).publish(eq(Topics.BADGE_EARNED), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void the_association_is_announced_its_own_badge() {
        var at = NOW.atOffset(ZoneOffset.UTC);
        when(repository.awardBadges(association, at))
                .thenReturn(List.of(new BadgeAward("HERO", "Héros Anti-Gaspillage", 100)));

        service.creditCollection(donor, association, donation, new BigDecimal("100"), NOW);

        verify(outbox).publish(eq(Topics.BADGE_EARNED), eq(association),
                eq(new BadgeEarned(association, "HERO", "Héros Anti-Gaspillage", 100)));
    }

    @Test
    void nothing_is_published_when_no_new_badge_is_earned() {
        service.creditCollection(donor, association, donation, new BigDecimal("5"), NOW);

        verify(outbox, never()).publish(eq(Topics.BADGE_EARNED), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void a_penalty_never_awards_a_badge() {
        service.penalize(association, donation, 20, NOW);

        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never())
                .awardBadges(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(outbox);
    }

    @Test
    void the_kilos_are_recorded_even_when_the_points_round_to_zero() {
        var weight = new BigDecimal("0.04");

        var credited = service.creditCollection(donor, association, donation, weight, NOW);

        assertThat(credited.donor()).isZero();
        assertThat(credited.association()).isZero();
        var at = NOW.atOffset(ZoneOffset.UTC);
        org.mockito.Mockito.verify(repository).credit(donor, 0, PointReason.COLLECTED_DONOR, donation, weight, at);
    }

    @Test
    void crediting_requires_the_transaction_of_the_collection() throws Exception {
        var method = PointsService.class.getMethod("creditCollection", UUID.class, UUID.class, UUID.class,
                BigDecimal.class, Instant.class);

        assertThat(method.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }

    @Test
    void a_penalty_removes_the_points_and_adds_no_kilos() {
        service.penalize(association, donation, 20, NOW);

        org.mockito.Mockito.verify(repository).credit(association, -20, PointReason.PENALTY, donation,
                BigDecimal.ZERO, NOW.atOffset(ZoneOffset.UTC));
    }

    @Test
    void a_penalty_requires_the_transaction_of_the_release() throws Exception {
        var method = PointsService.class.getMethod("penalize", UUID.class, UUID.class, int.class, Instant.class);

        assertThat(method.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }
}
