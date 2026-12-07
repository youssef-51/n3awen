package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class NotificationQueryServiceTest {

    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final NotificationQueryService service = new NotificationQueryService(repository);
    private final UUID userId = UUID.randomUUID();

    private Notification notification() {
        return new Notification(UUID.randomUUID(), userId, "donation.created", "Nouveau don",
                "Nouveau don à 800 m : Pain", UUID.randomUUID(), Instant.parse("2026-12-14T10:15:30Z"));
    }

    /** Appelle le service puis renvoie la demande de page qu'il a transmise au repository. */
    private Pageable requestedPage(int page, int size) {
        when(repository.findByUserId(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<Notification>(List.of()));

        service.list(userId, page, size);

        var captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByUserId(eq(userId), captor.capture());
        return captor.getValue();
    }

    @Test
    void newest_notifications_come_first() {
        var pageable = requestedPage(0, 20);

        assertThat(pageable.getSort().getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void the_page_size_is_capped_at_fifty() {
        assertThat(requestedPage(0, 500).getPageSize()).isEqualTo(50);
    }

    @Test
    void a_negative_page_or_zero_size_is_corrected() {
        var pageable = requestedPage(-3, 0);

        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(1);
    }

    @Test
    void the_response_carries_the_notification_fields() {
        when(repository.findByUserId(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<Notification>(List.of(notification())));

        var page = service.list(userId, 0, 20);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content().get(0).message()).isEqualTo("Nouveau don à 800 m : Pain");
        assertThat(page.content().get(0).read()).isFalse();
    }

    @Test
    void the_unread_count_is_the_one_of_the_connected_user() {
        when(repository.countByUserIdAndReadFalse(userId)).thenReturn(7L);

        assertThat(service.unreadCount(userId)).isEqualTo(7);
    }

    @Test
    void marking_a_notification_as_read_only_touches_the_users_own_notification() {
        UUID id = UUID.randomUUID();
        when(repository.markRead(id, userId)).thenReturn(1);

        service.markRead(userId, id);

        verify(repository).markRead(id, userId);
        verify(repository, never()).existsByIdAndUserId(any(), any());
    }

    @Test
    void marking_an_already_read_notification_is_not_an_error() {
        UUID id = UUID.randomUUID();
        when(repository.markRead(id, userId)).thenReturn(0);
        when(repository.existsByIdAndUserId(id, userId)).thenReturn(true);

        service.markRead(userId, id); // ne lève rien : appeler deux fois donne le même résultat
    }

    @Test
    void an_unknown_notification_or_one_of_another_user_is_404() {
        UUID id = UUID.randomUUID();
        when(repository.markRead(id, userId)).thenReturn(0);
        when(repository.existsByIdAndUserId(id, userId)).thenReturn(false);

        assertThatThrownBy(() -> service.markRead(userId, id))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void read_all_marks_every_unread_notification_of_the_user() {
        service.markAllRead(userId);

        verify(repository).markAllRead(userId);
    }
}
