package ma.n3awen.core.moderation.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.moderation.dto.AdminReportResponse;
import ma.n3awen.core.moderation.dto.DonationVisibilityRequest;
import ma.n3awen.core.moderation.dto.ReportDecisionRequest;
import ma.n3awen.core.moderation.model.ReportStatus;
import ma.n3awen.core.moderation.service.AdminModerationService;
import ma.n3awen.core.shared.api.PageResponse;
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

/** Écran « Signalements » (US-28). Réservé à ADMIN par SecurityConfig (/api/admin/**). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin")
public class AdminModerationController {

    private final AdminModerationService service;

    @GetMapping("/reports")
    public PageResponse<AdminReportResponse> list(
            @RequestParam(required = false) ReportStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(status, page, size);
    }

    @PatchMapping("/reports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                       @Valid @RequestBody ReportDecisionRequest request) {
        service.decide(UUID.fromString(jwt.getSubject()), id, request.decision(), request.reason());
    }

    @PatchMapping("/donations/{id}/visibility")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeVisibility(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                 @Valid @RequestBody DonationVisibilityRequest request) {
        service.changeVisibility(UUID.fromString(jwt.getSubject()), id, request.hidden(),
                Boolean.TRUE.equals(request.delete()), request.reason());
    }
}
