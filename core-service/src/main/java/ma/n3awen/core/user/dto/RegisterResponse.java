package ma.n3awen.core.user.dto;

import java.util.UUID;

public record RegisterResponse(UUID id, String status, String message) {
}
