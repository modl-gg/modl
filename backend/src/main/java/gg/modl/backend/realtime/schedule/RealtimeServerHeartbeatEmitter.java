package gg.modl.backend.realtime.schedule;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.config.RealtimeWebSocketConfig;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Slf4j
@Component
public class RealtimeServerHeartbeatEmitter {
    private final RealtimeProperties properties;
    private final RealtimeConnectionRegistry connectionRegistry;
    private final RealtimeCodec codec;
    private final RealtimeSessionOperations sessionOperations;
    private final Executor deliveryExecutor;

    public RealtimeServerHeartbeatEmitter(
        RealtimeProperties properties,
        RealtimeConnectionRegistry connectionRegistry,
        RealtimeCodec codec,
        RealtimeSessionOperations sessionOperations,
        @Qualifier(RealtimeWebSocketConfig.HEARTBEAT_DELIVERY_EXECUTOR) Executor deliveryExecutor
    ) {
        this.properties = properties;
        this.connectionRegistry = connectionRegistry;
        this.codec = codec;
        this.sessionOperations = sessionOperations;
        this.deliveryExecutor = deliveryExecutor;
    }

    @Scheduled(fixedDelayString = "${modl.realtime.ws.server-heartbeat-interval-ms:25000}")
    public void emitHeartbeats() {
        if (!properties.isEnabled()) {
            return;
        }

        for (RealtimeConnectionRegistry.RealtimeConnectionSnapshot snapshot : connectionRegistry.snapshot()) {
            if (isLive(snapshot)) {
                deliveryExecutor.execute(() -> sendKeepaliveIfStillLive(snapshot));
            }
        }
    }

    private void sendKeepaliveIfStillLive(RealtimeConnectionRegistry.RealtimeConnectionSnapshot snapshot) {
        if (isLive(snapshot)) {
            sendBestEffortKeepalive(snapshot);
        }
    }

    private void sendBestEffortKeepalive(RealtimeConnectionRegistry.RealtimeConnectionSnapshot snapshot) {
        RealtimeConnectionState state = snapshot.state();
        try {
            sessionOperations.deliver(
                snapshot.session(), state, codec.heartbeatWithoutEventId(state.nextOutboundHeartbeatSequence()));
        } catch (RuntimeException exception) {
            log.warn("Failed to send realtime heartbeat connection={}", state.getConnectionId(), exception);
        }
    }

    private static boolean isLive(RealtimeConnectionRegistry.RealtimeConnectionSnapshot snapshot) {
        RealtimeConnectionState state = snapshot.state();
        WebSocketSession session = snapshot.session();
        return state.isAuthenticated()
            && !state.isClosing()
            && state.getTerminalSince() == null
            && session.isOpen();
    }
}
