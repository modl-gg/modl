package gg.modl.backend.realtime.lifecycle;

import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeUnauthenticatedSlot;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

@Component
@RequiredArgsConstructor
public class RealtimeConnectionCleanup {
    private final RealtimeConnectionRegistry connectionRegistry;
    private final RealtimeMessageRateLimiter rateLimiter;
    private final PluginInboundBudget pluginBudget;
    private final RealtimeUnauthenticatedConnectionLimiter connectionLimiter;
    private final RealtimeMetrics metrics;
    private final ApplicationEventPublisher events;

    public void unregister(WebSocketSession session, CloseStatus status) {
        RealtimeUnauthenticatedSlot.release(session.getAttributes(), connectionLimiter);
        connectionRegistry.markTerminal(session);
        connectionRegistry.unregister(session).ifPresent(state -> {
            forget(state);
            metrics.recordDisconnect(status);
        });
    }

    private void forget(RealtimeConnectionState state) {
        rateLimiter.forget(state);
        pluginBudget.forget(state);
        events.publishEvent(new RealtimeConnectionClosedEvent(state));
    }

    public void recordTransportError(RealtimeConnectionState state, Throwable exception) {
        metrics.recordTransportError(state, exception);
    }
}
