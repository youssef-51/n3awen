package ma.n3awen.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
}
