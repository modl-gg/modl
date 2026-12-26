package gg.modl.backend.realtime.schedule;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry.RealtimeConnectionSnapshot;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeServerHeartbeatEmitter {
    static final long INTERVAL_MILLIS = 25_000;

    private final RealtimeProperties properties;
    private final RealtimeConnectionRegistry connectionRegistry;
    private final RealtimeCodec codec;
    private final RealtimeSessionOperations sessionOperations;

    @Scheduled(fixedDelay = INTERVAL_MILLIS)
    public void emitHeartbeats() {
        if (!properties.isEnabled()) {
            return;
        }

        for (RealtimeConnectionSnapshot snapshot : connectionRegistry.snapshot()) {
            if (isLive(snapshot)) {
                sendBestEffortKeepalive(snapshot);
            }
        }
    }

    private void sendBestEffortKeepalive(RealtimeConnectionSnapshot snapshot) {
        RealtimeConnectionState state = snapshot.state();
        try {
            sessionOperations.deliver(
                snapshot.session(), state, codec.heartbeatWithoutEventId(state.nextOutboundHeartbeatSequence()));
        } catch (RuntimeException exception) {
            log.warn("Failed to send realtime heartbeat connection={}", state.getConnectionId(), exception);
        }
    }

    private static boolean isLive(RealtimeConnectionSnapshot snapshot) {
        RealtimeConnectionState state = snapshot.state();
        return state.isAuthenticated()
            && !state.isClosing()
            && state.getTerminalSince() == null
            && snapshot.session().isOpen();
    }
}
