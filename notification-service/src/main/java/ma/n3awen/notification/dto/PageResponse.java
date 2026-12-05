package ma.n3awen.notification.dto;

import java.util.List;

/** Page de résultats, même forme que dans core-service (voir docs/api/openapi.yaml). */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
}
