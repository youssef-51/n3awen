package ma.n3awen.core.user.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.dto.BlockedAssociationResponse;
import ma.n3awen.core.user.service.AdminBlockService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** « Blocages » (N3W-28). Réservé à ADMIN par SecurityConfig (/api/admin/**). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/associations")
public class AdminBlockController {

    private final AdminBlockService service;

    /** Associations dont les réservations sont bloquées en ce moment. */
    @GetMapping("/blocked")
    public List<BlockedAssociationResponse> blocked() {
        return service.listBlocked();
    }

    /** Lève le blocage avant terme (404 si ce n'est pas une association, 409 si elle n'est pas bloquée). */
    @DeleteMapping("/{id}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.unblock(UUID.fromString(jwt.getSubject()), id);
    }
}
