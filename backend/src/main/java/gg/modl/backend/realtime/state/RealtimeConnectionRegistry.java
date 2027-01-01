package gg.modl.backend.realtime.state;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

@Component
@RequiredArgsConstructor
public class RealtimeConnectionRegistry {
    private static final String TERMINAL_ATTRIBUTE = "realtime.terminal";

    private final RealtimeProperties properties;
    private final Clock clock;
    private final ConcurrentMap<String, ConnectionEntry> connections = new ConcurrentHashMap<>();

    public RealtimeConnectionState register(WebSocketSession session) {
        if (isTerminal(session)) {
            throw new IllegalStateException("Realtime session is terminal");
        }
        RealtimeConnectionState state = new RealtimeConnectionState(
            new RealtimeOutbox(properties.getOutboxMaxMessages(), properties.getOutboxMaxBytes()), clock);
        connections.put(session.getId(), new ConnectionEntry(decorate(session), state));
        return state;
    }

    public Optional<RealtimeConnectionState> get(WebSocketSession session) {
        return Optional.ofNullable(connections.get(session.getId()))
            .map(ConnectionEntry::state);
    }

    public Optional<RealtimeConnectionState> unregister(WebSocketSession session) {
        return Optional.ofNullable(connections.remove(session.getId()))
            .map(ConnectionEntry::state);
    }

    public Optional<WebSocketSession> getSession(WebSocketSession session) {
        return Optional.ofNullable(connections.get(session.getId()))
            .map(ConnectionEntry::session);
    }

    public void markTerminal(WebSocketSession session) {
        Map<String, Object> attributes = session.getAttributes();
        if (attributes != null) {
            attributes.put(TERMINAL_ATTRIBUTE, true);
        }
    }

    public boolean isTerminal(WebSocketSession session) {
        Map<String, Object> attributes = session.getAttributes();
        return attributes != null && Boolean.TRUE.equals(attributes.get(TERMINAL_ATTRIBUTE));
    }

    public long countOf(RealtimePrincipal principal) {
        return connections.values().stream()
            .map(ConnectionEntry::state)
            .filter(RealtimeConnectionState::isAuthenticated)
            .filter(state -> Objects.equals(state.getPrincipal().email(), principal.email()))
            .count();
    }

    public List<RealtimeConnectionSnapshot> snapshot() {
        return connections.entrySet().stream()
            .map(entry -> toSnapshot(entry.getKey(), entry.getValue()))
            .toList();
    }

    private static RealtimeConnectionSnapshot toSnapshot(String sessionId, ConnectionEntry entry) {
        return new RealtimeConnectionSnapshot(sessionId, entry.session(), entry.state());
    }

    private WebSocketSession decorate(WebSocketSession session) {
        if (session instanceof ConcurrentWebSocketSessionDecorator) {
            return session;
        }
        return new ConcurrentWebSocketSessionDecorator(
            session,
            properties.getSendTimeLimitMs(),
            properties.getSendBufferSizeBytes(),
            ConcurrentWebSocketSessionDecorator.OverflowStrategy.TERMINATE
        );
    }

    private record ConnectionEntry(WebSocketSession session, RealtimeConnectionState state) {
    }

    public record RealtimeConnectionSnapshot(
        String sessionId,
        WebSocketSession session,
        RealtimeConnectionState state
    ) {
    }
}
