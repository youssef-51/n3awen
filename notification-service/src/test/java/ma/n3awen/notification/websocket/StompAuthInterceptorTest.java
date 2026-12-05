package ma.n3awen.notification.websocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

class StompAuthInterceptorTest {

    private final JwtDecoder decoder = mock(JwtDecoder.class);
    private final MessageChannel channel = mock(MessageChannel.class);
    private final StompAuthInterceptor interceptor = new StompAuthInterceptor(decoder);
    private final String userId = UUID.randomUUID().toString();

    private Jwt jwt(String role) {
        var builder = Jwt.withTokenValue("tok").header("alg", "none").subject(userId);
        if (role != null) {
            builder.claim("role", role);
        }
        return builder.build();
    }

    private StompHeaderAccessor connect(String authorization) {
        var accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorization != null) {
            accessor.setNativeHeader("Authorization", authorization);
        }
        accessor.setLeaveMutable(true);
        interceptor.preSend(message(accessor), channel);
        return accessor;
    }

    private static Message<byte[]> message(StompHeaderAccessor accessor) {
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private void subscribe(String role, String destination) {
        var accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        if (role != null) {
            accessor.setUser(new UsernamePasswordAuthenticationToken(userId, null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        }
        accessor.setLeaveMutable(true);
        interceptor.preSend(message(accessor), channel);
    }

    @Test
    void connect_with_a_valid_token_binds_the_session_to_the_user_and_role() throws Exception {
        when(decoder.decode("tok")).thenReturn(jwt("ASSOCIATION"));

        var accessor = connect("Bearer tok");

        assertThat(accessor.getUser().getName()).isEqualTo(userId);
        var auth = (UsernamePasswordAuthenticationToken) accessor.getUser();
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ASSOCIATION");
    }

    @Test
    void connect_without_a_token_is_refused() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> connect("Basic abc")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void connect_with_an_invalid_token_is_refused() {
        when(decoder.decode("bad")).thenThrow(new JwtException("expired"));

        assertThatThrownBy(() -> connect("Bearer bad")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void every_logged_in_role_can_follow_its_own_notifications() {
        subscribe("DONOR", "/user/queue/notifications");
        subscribe("ASSOCIATION", "/user/queue/notifications");
        subscribe("ADMIN", "/user/queue/notifications");
    }

    @Test
    void donation_pins_are_for_associations_and_admins_only() {
        subscribe("ASSOCIATION", "/topic/donations");
        subscribe("ADMIN", "/topic/donations");

        assertThatThrownBy(() -> subscribe("DONOR", "/topic/donations"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void an_unauthenticated_subscription_is_refused() {
        assertThatThrownBy(() -> subscribe(null, "/user/queue/notifications"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void any_other_destination_is_refused() {
        assertThatThrownBy(() -> subscribe("ADMIN", "/topic/admin-secrets"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscribe("ASSOCIATION", "/queue/notifications-of-someone-else"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
