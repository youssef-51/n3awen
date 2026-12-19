package ma.n3awen.core.shared.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import ma.n3awen.core.shared.retention.RetentionRepository.RejectedDocument;
import ma.n3awen.core.shared.storage.DocumentStorage;
import org.junit.jupiter.api.Test;

class RetentionJobTest {

    private static final Instant NOW = Instant.parse("2026-12-14T03:15:00Z");

    private final RetentionRepository repository = mock(RetentionRepository.class);
    private final DocumentStorage documents = mock(DocumentStorage.class);
    private final RetentionJob job = new RetentionJob(repository, documents, Clock.fixed(NOW, ZoneOffset.UTC),
            Duration.ofDays(7), Duration.ofDays(30));

    @Test
    void deletes_the_outbox_events_published_more_than_7_days_ago() {
        when(repository.deletePublishedOutboxBefore(any())).thenReturn(12);

        assertThat(job.purgeOutbox(NOW)).isEqualTo(12);

        verify(repository).deletePublishedOutboxBefore(Instant.parse("2026-12-07T03:15:00Z"));
    }

    @Test
    void deletes_the_file_then_forgets_the_key_of_a_document_rejected_more_than_30_days_ago() {
        UUID association = UUID.randomUUID();
        when(repository.findRejectedDocumentsBefore(any(), anyInt()))
                .thenReturn(List.of(new RejectedDocument(association, "docs/a.pdf")));
        when(repository.clearDocumentKey(association, "docs/a.pdf")).thenReturn(true);

        assertThat(job.purgeRejectedDocuments(NOW)).isEqualTo(1);

        verify(repository).findRejectedDocumentsBefore(Instant.parse("2026-11-14T03:15:00Z"),
                RetentionJob.DOCUMENTS_PER_RUN);
        verify(documents).delete("docs/a.pdf");
    }

    @Test
    void keeps_the_key_when_the_storage_is_down_so_the_next_night_retries() {
        UUID association = UUID.randomUUID();
        when(repository.findRejectedDocumentsBefore(any(), anyInt()))
                .thenReturn(List.of(new RejectedDocument(association, "docs/a.pdf")));
        doThrow(new IllegalStateException("MinIO indisponible")).when(documents).delete("docs/a.pdf");

        assertThat(job.purgeRejectedDocuments(NOW)).isZero();

        verify(repository, never()).clearDocumentKey(any(), any());
    }

    @Test
    void one_failing_document_does_not_stop_the_others() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(repository.findRejectedDocumentsBefore(any(), anyInt())).thenReturn(List.of(
                new RejectedDocument(first, "docs/a.pdf"), new RejectedDocument(second, "docs/b.pdf")));
        doThrow(new IllegalStateException("erreur")).when(documents).delete("docs/a.pdf");
        when(repository.clearDocumentKey(second, "docs/b.pdf")).thenReturn(true);

        assertThat(job.purgeRejectedDocuments(NOW)).isEqualTo(1);
    }

    @Test
    void a_failing_outbox_purge_does_not_prevent_the_documents_purge() {
        doThrow(new IllegalStateException("base indisponible")).when(repository).deletePublishedOutboxBefore(any());

        job.run();

        verify(repository).findRejectedDocumentsBefore(any(), anyInt());
    }
}
