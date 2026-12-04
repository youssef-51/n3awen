package ma.n3awen.core.user.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.shared.api.PageResponse;
import ma.n3awen.core.user.dto.AdminAssociationResponse;
import ma.n3awen.core.user.dto.DocumentUrlResponse;
import ma.n3awen.core.user.dto.VerificationDecisionRequest;
import ma.n3awen.core.user.model.VerificationStatus;
import ma.n3awen.core.user.service.AdminAssociationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** « Associations à valider » (US-03). Réservé à ADMIN par SecurityConfig (/api/admin/**). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/associations")
public class AdminAssociationController {

    private final AdminAssociationService service;

    @GetMapping
    public PageResponse<AdminAssociationResponse> list(
            @RequestParam(defaultValue = "PENDING") VerificationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(status, page, size);
    }

    @PatchMapping("/{id}/verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                       @Valid @RequestBody VerificationDecisionRequest request) {
        service.decide(UUID.fromString(jwt.getSubject()), id, request.decision(), request.reason());
    }

    /** URL signée du scan, valable 5 minutes. */
    @GetMapping("/{id}/document")
    public DocumentUrlResponse document(@PathVariable UUID id) {
        return service.documentUrl(id);
    }
}
