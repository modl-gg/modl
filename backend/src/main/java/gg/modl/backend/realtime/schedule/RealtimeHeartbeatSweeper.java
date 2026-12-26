package gg.modl.backend.realtime.schedule;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.metrics.RealtimeRejectReason;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCloseStatuses;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

@Component
@RequiredArgsConstructor
public class RealtimeHeartbeatSweeper {
    static final long INTERVAL_MILLIS = 15_000;
    static final CloseStatus HEARTBEAT_TIMEOUT =
        RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_HEARTBEAT_TIMEOUT, "Realtime heartbeat timed out");
    static final CloseStatus HANDSHAKE_TIMEOUT =
        RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_HANDSHAKE_TIMEOUT, "Realtime ClientHello timed out");
    private static final String HEARTBEAT_TIMEOUT_REASON = "heartbeat_timeout";

    private final RealtimeProperties properties;
    private final RealtimeConnectionRegistry connectionRegistry;
    private final RealtimeConnectionCleanup connectionCleanup;
    private final RealtimeMetrics metrics;
    private final RealtimeSessionOperations sessionOperations;
    private final Clock clock;

    @Scheduled(fixedDelay = INTERVAL_MILLIS)
    public void closeTimedOutSessions() {
        if (!properties.isEnabled()) {
            return;
        }

        Instant now = clock.instant();
        Instant heartbeatCutoff = now.minusSeconds(properties.getHeartbeatTimeoutSeconds());
        Instant handshakeCutoff = now.minusSeconds(properties.getHandshakeTimeoutSeconds());
        for (RealtimeConnectionRegistry.RealtimeConnectionSnapshot snapshot : connectionRegistry.snapshot()) {
            RealtimeConnectionState state = snapshot.state();
            WebSocketSession session = snapshot.session();
            Instant terminalSince = state.getTerminalSince();
            if (terminalSince != null
                && terminalSince.isBefore(now.minusMillis(properties.getTerminalGraceMs()))) {
                metrics.recordReject(state, RealtimeRejectReason.TERMINAL_FORCE_EVICT);
                connectionCleanup.unregister(session, CloseStatus.NO_CLOSE_FRAME);
                continue;
            }
            if (!session.isOpen()) {
                connectionCleanup.unregister(session, CloseStatus.NO_CLOSE_FRAME);
                continue;
            }
            if (!state.isAuthenticated()) {
                if (state.getConnectedAt().isBefore(handshakeCutoff)) {
                    metrics.recordReject(state, RealtimeRejectReason.HANDSHAKE_TIMEOUT);
                    close(session, state, HANDSHAKE_TIMEOUT, RealtimeRejectReason.HANDSHAKE_TIMEOUT.getTag());
                }
                continue;
            }
            if (!state.getLastHeartbeat().isBefore(heartbeatCutoff)) {
                continue;
            }

            metrics.recordTimeoutClose(state);
            close(session, state, HEARTBEAT_TIMEOUT, HEARTBEAT_TIMEOUT_REASON);
        }
    }

    private void close(WebSocketSession session, RealtimeConnectionState state, CloseStatus status, String metricReason) {
        sessionOperations.requestClose(session, state, status, metricReason);
    }
}
