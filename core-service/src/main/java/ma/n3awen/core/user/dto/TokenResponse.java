package ma.n3awen.core.user.dto;

public record TokenResponse(String accessToken, String refreshToken, long expiresInSeconds, String role, String status) {
}
