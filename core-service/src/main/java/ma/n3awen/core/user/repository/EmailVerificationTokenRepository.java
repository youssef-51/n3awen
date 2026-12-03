package ma.n3awen.core.user.repository;

import java.util.Optional;
import java.util.UUID;
import ma.n3awen.core.user.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, UUID> {

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);
}
