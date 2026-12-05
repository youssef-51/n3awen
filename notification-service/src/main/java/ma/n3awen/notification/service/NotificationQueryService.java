package ma.n3awen.notification.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.notification.dto.NotificationResponse;
import ma.n3awen.notification.dto.PageResponse;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Notifications d'un utilisateur, des plus récentes aux plus anciennes (rattrapage à la reconnexion). */
@Service
@RequiredArgsConstructor
public class NotificationQueryService {

    static final int MAX_SIZE = 50;

    private final NotificationRepository notifications;

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(UUID userId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_SIZE);
        var result = notifications.findByUserId(userId,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
        return new PageResponse<>(result.getContent().stream().map(NotificationQueryService::toResponse).toList(),
                safePage, safeSize, result.getTotalElements(), result.getTotalPages());
    }

    private static NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getDonationId(),
                n.isRead(), n.getCreatedAt());
    }
}
