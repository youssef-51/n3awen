package ma.n3awen.notification.websocket;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

class WebSocketMetricsTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final WebSocketMetrics metrics = new WebSocketMetrics(meters);

    private double connections() {
        return meters.get("n3awen.websocket.connections").gauge().value();
    }

    private static Message<byte[]> connected(String sessionId) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECTED);
        accessor.setSessionId(sessionId);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private SessionDisconnectEvent disconnect(String sessionId) {
        return new SessionDisconnectEvent(this, MessageBuilder.createMessage(new byte[0],
                StompHeaderAccessor.create(StompCommand.DISCONNECT).getMessageHeaders()), sessionId,
                CloseStatus.NORMAL);
    }

    @Test
    void counts_open_sessions() {
        metrics.onConnected(new SessionConnectedEvent(this, connected("s1")));
        metrics.onConnected(new SessionConnectedEvent(this, connected("s2")));
        assertThat(connections()).isEqualTo(2.0);

        metrics.onDisconnect(disconnect("s1"));

        assertThat(connections()).isEqualTo(1.0);
    }

    @Test
    void closing_a_session_that_never_connected_does_not_go_below_zero() {
        metrics.onDisconnect(disconnect("jamais-connectee"));

        assertThat(connections()).isEqualTo(0.0);
    }

    @Test
    void the_same_session_is_counted_once() {
        metrics.onConnected(new SessionConnectedEvent(this, connected("s1")));
        metrics.onConnected(new SessionConnectedEvent(this, connected("s1")));

        assertThat(connections()).isEqualTo(1.0);
    }
}
