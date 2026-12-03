package ma.n3awen.core.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;

/**
 * Compte utilisateur. La colonne "location" (geography) n'est volontairement pas mappée :
 * elle est écrite par une requête native (UserRepository.insert) et lue par PostGIS dans le module matching.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(length = 30)
    private String phone;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(length = 100)
    private String quartier;

    @Column(length = 255)
    private String address;

    @Column(nullable = false)
    private int points;

    @Column(name = "total_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalKg = BigDecimal.ZERO;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    @Column(nullable = false, length = 5)
    private String locale;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public User(UUID id, UserType type, AccountStatus status, String name, String email,
                boolean emailVerified, String passwordHash, String locale) {
        this.id = id;
        this.type = type;
        this.status = status;
        this.name = name;
        this.email = email;
        this.emailVerified = emailVerified;
        this.passwordHash = passwordHash;
        this.locale = locale;
    }

}
