package ma.n3awen.notification.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.notification.dto.NotificationResponse;
import ma.n3awen.notification.dto.PageResponse;
import ma.n3awen.notification.service.NotificationQueryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationQueryService service;

    /** Mes notifications, plus récentes d'abord : les associations hors ligne y retrouvent les dons manqués. */
    @GetMapping
    public PageResponse<NotificationResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()), page, size);
    }
}
