package ma.n3awen.core.moderation.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.moderation.dto.ReportRequest;
import ma.n3awen.core.moderation.service.ReportService;
import ma.n3awen.core.user.model.UserType;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** US-28 : signaler un don (association) ou l'association d'une collecte (donateur). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/donations/{id}/reports")
public class ReportController {

    private final ReportService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void report(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReportRequest request) {
        service.report(UUID.fromString(jwt.getSubject()), UserType.valueOf(jwt.getClaimAsString("role")), id, request);
    }
}
