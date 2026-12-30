package ma.n3awen.core.user.repository;

import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.user.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Le dernier jeton envoyé à ce compte (pour limiter les demandes). */
    Optional<PasswordResetToken> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    /** Une nouvelle demande, ou un mot de passe changé, annule tous les liens encore valables. */
    @Modifying
    @Query("update PasswordResetToken t set t.used = true where t.userId = :userId and t.used = false")
    int invalidateAllFor(@Param("userId") UUID userId);
}
