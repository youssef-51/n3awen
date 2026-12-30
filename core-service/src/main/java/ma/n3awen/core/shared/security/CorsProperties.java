package ma.n3awen.core.shared.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Origines autorisées à appeler l'API depuis un navigateur (section "n3awen.cors" de application.yml). */
@ConfigurationProperties(prefix = "n3awen.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
