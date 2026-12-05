package ma.n3awen.notification.websocket;

import java.security.Principal;
import java.util.List;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Le navigateur ne peut pas ajouter d'en-tête HTTP sur un WebSocket :
 * le frontend envoie "Authorization: Bearer <token>" dans la trame STOMP CONNECT.
 * On vérifie le token et on associe la session à l'utilisateur (subject = id utilisateur, rôle = claim "role").
 *
 * <p>À l'abonnement (SUBSCRIBE) on contrôle la destination :
 * <ul>
 *   <li>/user/queue/notifications : tout utilisateur connecté (Spring ne livre que les messages de SON identifiant) ;</li>
 *   <li>/topic/donations : associations et administrateurs seulement (position des dons disponibles).</li>
 * </ul>
 * Toute autre destination est refusée.
 */
@Component
public class StompAuthInterceptor implements ChannelInterceptor {

    static final String NOTIFICATIONS_DESTINATION = "/user/queue/notifications";
    static final String DONATIONS_DESTINATION = "/topic/donations";

    private final JwtDecoder jwtDecoder;

    public StompAuthInterceptor(JwtDecoder jwtDecoder) {
        this.jwtDecoder = jwtDecoder;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }
        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            authenticate(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            authorizeSubscription(accessor.getUser(), accessor.getDestination());
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new IllegalArgumentException("JWT manquant dans la trame CONNECT");
        }
        try {
            Jwt jwt = jwtDecoder.decode(header.substring(7));
            String role = jwt.getClaimAsString("role");
            List<GrantedAuthority> authorities = role == null
                    ? List.of()
                    : List.of(new SimpleGrantedAuthority("ROLE_" + role));
            accessor.setUser(new UsernamePasswordAuthenticationToken(jwt.getSubject(), null, authorities));
        } catch (JwtException e) {
            throw new IllegalArgumentException("JWT invalide", e);
        }
    }

    private static void authorizeSubscription(Principal user, String destination) {
        if (!(user instanceof Authentication authentication) || !authentication.isAuthenticated()) {
            throw new IllegalArgumentException("Abonnement refusé : session non authentifiée");
        }
        if (NOTIFICATIONS_DESTINATION.equals(destination)) {
            return;
        }
        if (DONATIONS_DESTINATION.equals(destination)) {
            boolean allowed = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .anyMatch(a -> a.equals("ROLE_ASSOCIATION") || a.equals("ROLE_ADMIN"));
            if (!allowed) {
                throw new IllegalArgumentException("Abonnement refusé : réservé aux associations");
            }
            return;
        }
        throw new IllegalArgumentException("Destination inconnue : " + destination);
    }
}
