package ma.n3awen.core.user.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.dto.AdminUserResponse;
import ma.n3awen.core.user.model.AccountStatus;
import ma.n3awen.core.user.model.UserType;
import ma.n3awen.core.user.model.VerificationStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Liste des comptes pour le back-office (US-05), avec le dossier des associations. */
@Repository
@RequiredArgsConstructor
public class AdminUserRepository {

    private final JdbcClient jdbc;

    public List<AdminUserResponse> search(UserType type, AccountStatus status, int limit, long offset) {
        return jdbc.sql("""
                SELECT u.id, u.type, u.status, u.name, u.email, u.created_at,
                       ap.verification_status, ap.legal_name, ap.registration_number
                FROM users u
                LEFT JOIN association_profiles ap ON ap.user_id = u.id
                WHERE (CAST(:type AS varchar) IS NULL OR u.type = :type)
                  AND (CAST(:status AS varchar) IS NULL OR u.status = :status)
                ORDER BY u.created_at DESC, u.id
                LIMIT :limit OFFSET :offset
                """)
                .param("type", type == null ? null : type.name())
                .param("status", status == null ? null : status.name())
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, rowNum) -> {
                    String verification = rs.getString("verification_status");
                    return new AdminUserResponse(
                            rs.getObject("id", UUID.class),
                            UserType.valueOf(rs.getString("type")),
                            AccountStatus.valueOf(rs.getString("status")),
                            rs.getString("name"),
                            rs.getString("email"),
                            verification == null ? null : VerificationStatus.valueOf(verification),
                            rs.getString("legal_name"),
                            rs.getString("registration_number"),
                            rs.getObject("created_at", OffsetDateTime.class).toInstant());
                })
                .list();
    }

    public long count(UserType type, AccountStatus status) {
        return jdbc.sql("""
                SELECT count(*) FROM users u
                WHERE (CAST(:type AS varchar) IS NULL OR u.type = :type)
                  AND (CAST(:status AS varchar) IS NULL OR u.status = :status)
                """)
                .param("type", type == null ? null : type.name())
                .param("status", status == null ? null : status.name())
                .query((rs, rowNum) -> rs.getLong(1))
                .single();
    }
}
