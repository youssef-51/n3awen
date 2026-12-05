package ma.n3awen.core.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ajoute l'heure du serveur (millisecondes depuis 1970, UTC) dans l'en-tête X-Server-Time de chaque réponse.
 * Le frontend s'en sert pour afficher les comptes à rebours à partir de expiresAt sans dépendre de l'horloge
 * du téléphone (US-16). Exécuté avant Spring Security : les réponses 401, 403 et les erreurs métier l'ont aussi.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class ServerTimeFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Server-Time";

    private final Clock clock;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader(HEADER, Long.toString(clock.millis()));
        chain.doFilter(request, response);
    }
}
