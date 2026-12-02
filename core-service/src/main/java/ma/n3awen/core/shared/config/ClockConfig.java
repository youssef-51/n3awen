package ma.n3awen.core.shared.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Horloge injectable : toujours utiliser clock.instant() au lieu de Instant.now(),
 * pour pouvoir tester les expirations (TTL, heure limite) sans attendre.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
