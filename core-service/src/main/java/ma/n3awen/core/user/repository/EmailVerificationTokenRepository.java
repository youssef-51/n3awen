package ma.n3awen.core.user.repository;

import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.user.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, UUID> {

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);

    /** Le dernier jeton envoyé à ce compte (pour limiter les renvois). */
    Optional<EmailVerificationToken> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    /** Un nouveau lien remplace les précédents : les anciens ne fonctionnent plus. */
    @Modifying
    @Query("update EmailVerificationToken t set t.used = true where t.userId = :userId and t.used = false")
    int invalidateAllFor(@Param("userId") UUID userId);
}
