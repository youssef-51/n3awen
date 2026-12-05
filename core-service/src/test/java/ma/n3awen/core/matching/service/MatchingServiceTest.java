package ma.n3awen.core.matching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.repository.MatchingRepository;
import ma.n3awen.core.matching.repository.MatchingRepository.LocatedAssociation;
import ma.n3awen.core.user.model.GeoPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class MatchingServiceTest {

    private final AssociationGeoIndex index = mock(AssociationGeoIndex.class);
    private final MatchingRepository repository = mock(MatchingRepository.class);
    private final MatchingService service = new MatchingService(index, repository);

    private final GeoPoint donation = new GeoPoint(31.63, -8.0);
    private final UUID associationId = UUID.randomUUID();

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void recipients_come_from_the_redis_index_in_the_order_it_returns() {
        var near = new Recipient(UUID.randomUUID(), 800);
        var far = new Recipient(UUID.randomUUID(), 3300);
        when(index.search(31.63, -8.0, 5)).thenReturn(List.of(near, far));

        assertThat(service.findRecipients(donation, 5)).containsExactly(near, far);
        verify(repository, never()).findActiveAssociationsWithin(anyDouble(), anyDouble(), anyDouble());
    }

    @Test
    void when_redis_is_down_the_same_search_is_done_in_postgres() {
        var near = new Recipient(UUID.randomUUID(), 800);
        when(index.search(anyDouble(), anyDouble(), anyInt())).thenThrow(new IllegalStateException("redis down"));
        when(repository.findActiveAssociationsWithin(31.63, -8.0, 5000.0)).thenReturn(List.of(near));

        assertThat(service.findRecipients(donation, 5)).containsExactly(near);
    }

    @Test
    void an_active_association_is_added_to_the_index() {
        when(repository.findActiveAssociation(associationId))
                .thenReturn(Optional.of(new LocatedAssociation(associationId, 31.6, -7.99)));

        service.refreshAssociation(associationId);

        verify(index).add(associationId, 31.6, -7.99);
        verify(index, never()).remove(anyCollection());
    }

    @Test
    void an_association_that_is_not_active_any_more_is_removed_from_the_index() {
        when(repository.findActiveAssociation(associationId)).thenReturn(Optional.empty()); // suspendue, bannie...

        service.refreshAssociation(associationId);

        verify(index).remove(List.of(associationId.toString()));
        verify(index, never()).add(any(), anyDouble(), anyDouble());
    }

    @Test
    void inside_a_transaction_the_index_is_only_touched_after_the_commit() {
        when(repository.findActiveAssociation(associationId))
                .thenReturn(Optional.of(new LocatedAssociation(associationId, 31.6, -7.99)));
        TransactionSynchronizationManager.initSynchronization();

        service.refreshAssociation(associationId);

        verify(index, never()).add(any(), anyDouble(), anyDouble()); // pas encore validé en base
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(index).add(associationId, 31.6, -7.99);
    }

    @Test
    void a_rolled_back_transaction_never_touches_the_index() {
        TransactionSynchronizationManager.initSynchronization();

        service.refreshAssociation(associationId);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(repository, never()).findActiveAssociation(any());
        verify(index, never()).add(any(), anyDouble(), anyDouble());
    }

    @Test
    void a_redis_failure_does_not_make_the_status_change_fail() {
        when(repository.findActiveAssociation(associationId))
                .thenReturn(Optional.of(new LocatedAssociation(associationId, 31.6, -7.99)));
        doThrow(new IllegalStateException("redis down")).when(index).add(any(), anyDouble(), anyDouble());

        service.refreshAssociation(associationId); // ne doit pas lever d'exception
    }

    @Test
    void reindexing_adds_the_active_associations_and_removes_the_stale_members() {
        var kept = UUID.randomUUID();
        var stale = UUID.randomUUID();
        when(repository.findAllActiveAssociations()).thenReturn(List.of(
                new LocatedAssociation(associationId, 31.6, -7.99), new LocatedAssociation(kept, 31.7, -8.1)));
        when(index.members()).thenReturn(Set.of(kept.toString(), stale.toString()));

        int indexed = service.reindexAll();

        assertThat(indexed).isEqualTo(2);
        verify(index).add(associationId, 31.6, -7.99);
        verify(index).add(kept, 31.7, -8.1);
        verify(index).remove(Set.of(stale.toString()));
    }
}
