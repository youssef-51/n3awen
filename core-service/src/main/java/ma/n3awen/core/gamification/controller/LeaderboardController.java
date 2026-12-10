package ma.n3awen.core.gamification.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.gamification.dto.Leaderboard;
import ma.n3awen.core.gamification.service.LeaderboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** US-26 (N3W-36) : classements mensuels. Réservé aux utilisateurs connectés. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final LeaderboardService service;

    @GetMapping
    public Leaderboard leaderboard(@RequestParam(required = false) String scope,
                                   @RequestParam(required = false) String month,
                                   @AuthenticationPrincipal Jwt jwt) {
        return service.monthly(scope, month, UUID.fromString(jwt.getSubject()));
    }
}
