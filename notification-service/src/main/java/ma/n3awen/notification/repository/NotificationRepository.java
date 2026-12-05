package ma.n3awen.notification.repository;

import java.util.UUID;
import ma.n3awen.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** Notifications d'un utilisateur ; le tri (plus récentes d'abord) vient du Pageable. */
    Page<Notification> findByUserId(UUID userId, Pageable pageable);
}
