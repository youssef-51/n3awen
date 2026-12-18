package ma.n3awen.notification.repository;

import java.util.UUID;
import ma.n3awen.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** Notifications d'un utilisateur ; le tri (plus récentes d'abord) vient du Pageable. */
    Page<Notification> findByUserId(UUID userId, Pageable pageable);

    /** Pastille du nombre de non lues (index user_id, read, created_at). */
    long countByUserIdAndReadFalse(UUID userId);

    boolean existsByIdAndUserId(UUID id, UUID userId);

    /** Marque une notification de cet utilisateur comme lue ; renvoie 0 si elle l'était déjà ou n'est pas à lui. */
    @Modifying
    @Query("update Notification n set n.read = true where n.id = :id and n.userId = :userId and n.read = false")
    int markRead(@Param("id") UUID id, @Param("userId") UUID userId);

    /** Marque toutes les notifications non lues de l'utilisateur ; renvoie leur nombre. */
    @Modifying
    @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") UUID userId);

    /** Rétention (loi 09-08, minimisation) : supprime les notifications créées avant cette date ; renvoie leur nombre. */
    @Transactional
    @Modifying
    @Query("delete from Notification n where n.createdAt < :limit")
    int deleteCreatedBefore(@Param("limit") Instant limit);
}
