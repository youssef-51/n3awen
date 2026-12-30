package ma.n3awen.notification.websocket;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Métrique n3awen.websocket.connections : sessions STOMP ouvertes en ce moment (N3W-46).
 * Une session n'est comptée qu'une fois connectée (jeton valide) ; les fermetures de sessions jamais connectées
 * ne la font pas descendre sous zéro.
 */
@Component
public class WebSocketMetrics {

    private final Set<String> sessions = ConcurrentHashMap.newKeySet();

    public WebSocketMetrics(MeterRegistry meters) {
        Gauge.builder("n3awen.websocket.connections", sessions, Set::size)
                .description("Connexions WebSocket (STOMP) ouvertes")
                .register(meters);
    }

    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        String sessionId = StompHeaderAccessor.wrap(event.getMessage()).getSessionId();
        if (sessionId != null) {
            sessions.add(sessionId);
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        sessions.remove(event.getSessionId());
    }
}
