package gg.modl.backend.realtime.schedule;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeHeartbeatSweeperTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, clock);
    private final RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(properties, graph.registry(), graph.cleanup(),
        graph.metrics(), graph.operations(), clock);

    @BeforeEach
    void allowOneMessagePerMinute() {
        properties.setEnabled(true);
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        properties.setHeartbeatTimeoutSeconds(60);
        properties.setHandshakeTimeoutSeconds(5);
    }

    @Test
    void clearsRateLimitWindowWhenRemovingClosedSession() {
        RealtimeConnectionState state = register(RealtimeSockets.socket("closed", false));
        graph.rateLimiter().tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(graph.rateLimiter().tryAcquire(state));
    }

    @Test
    void heartbeatTimeoutUsesNormalCleanup() throws Exception {
        WebSocketSession session = RealtimeSockets.open("timeout");
        when(session.isOpen()).thenReturn(true, true, false);
        authenticate(session);
        clock.advance(Duration.ofSeconds(61));

        sweeper.closeTimedOutSessions();

        verify(session).close(RealtimeHeartbeatSweeper.HEARTBEAT_TIMEOUT);
        assertTrue(graph.registry().get(session).isEmpty());
        assertEquals(1.0, realtimeEventCount(graph.meters(), "timeout_close"));
        assertEquals(1.0, realtimeEventCount(graph.meters(), "disconnect"));
        assertEquals(1.0, realtimeEventCount(graph.meters(), "reconnect_close", "reason", "heartbeat_timeout"));
    }

    @Test
    void aHeartbeatRecordedOnTheSameClockKeepsTheSessionOpen() throws Exception {
        WebSocketSession session = RealtimeSockets.open("heartbeating");
        RealtimeConnectionState state = authenticate(session);
        clock.advance(Duration.ofSeconds(59));
        state.recordHeartbeat();
        clock.advance(Duration.ofSeconds(59));

        sweeper.closeTimedOutSessions();

        verify(session, never()).close(any(CloseStatus.class));
        assertTrue(graph.registry().get(session).isPresent());
    }

    @Test
    void unauthenticatedHandshakeTimeoutUsesNormalCleanup() throws Exception {
        WebSocketSession session = RealtimeSockets.open("unauthenticated");
        when(session.isOpen()).thenReturn(true, true, false);
        register(session);
        clock.advance(Duration.ofSeconds(6));

        sweeper.closeTimedOutSessions();

        verify(session).close(RealtimeHeartbeatSweeper.HANDSHAKE_TIMEOUT);
        assertTrue(graph.registry().get(session).isEmpty());
        assertEquals(1.0, realtimeEventCount(graph.meters(), "reject", "reason", "handshake_timeout"));
        assertEquals(1.0, realtimeEventCount(graph.meters(), "disconnect"));
        assertEquals(1.0, realtimeEventCount(graph.meters(), "reconnect_close", "reason", "handshake_timeout"));
    }

    @Test
    void heartbeatTimeoutCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        WebSocketSession session = RealtimeSockets.open("timeout-close-throws");
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(RealtimeHeartbeatSweeper.HEARTBEAT_TIMEOUT);
        RealtimeConnectionState state = authenticate(session);
        clock.advance(Duration.ofSeconds(61));
        graph.rateLimiter().tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(graph.registry().get(session).isEmpty());
        assertTrue(graph.rateLimiter().tryAcquire(state));
    }

    @Test
    void handshakeTimeoutCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        WebSocketSession session = RealtimeSockets.open("handshake-close-throws");
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(RealtimeHeartbeatSweeper.HANDSHAKE_TIMEOUT);
        RealtimeConnectionState state = register(session);
        clock.advance(Duration.ofSeconds(6));
        graph.rateLimiter().tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(graph.registry().get(session).isEmpty());
        assertTrue(graph.rateLimiter().tryAcquire(state));
    }

    @Test
    void unauthenticatedFreshSessionIsLeftOpen() throws Exception {
        WebSocketSession session = RealtimeSockets.open("fresh");
        register(session);

        sweeper.closeTimedOutSessions();

        verify(session, never()).close(any(CloseStatus.class));
        assertTrue(graph.registry().get(session).isPresent());
    }

    @Test
    void forceEvictsTerminalSessionWedgedOpenPastGrace() {
        WebSocketSession session = RealtimeSockets.open("wedged-open");
        RealtimeConnectionState state = authenticate(session);
        graph.rateLimiter().tryAcquire(state);
        state.markTerminal();
        clock.advance(Duration.ofMillis(properties.getTerminalGraceMs() + 1));

        sweeper.closeTimedOutSessions();

        assertTrue(graph.registry().get(session).isEmpty());
        assertTrue(graph.rateLimiter().tryAcquire(state));
        assertEquals(1.0, realtimeEventCount(graph.meters(), "reject", "reason", "terminal_force_evict"));
    }

    @Test
    void freshTerminalSessionIsNotForceEvicted() {
        WebSocketSession session = RealtimeSockets.open("fresh-terminal");
        authenticate(session).markTerminal();

        sweeper.closeTimedOutSessions();

        assertTrue(graph.registry().get(session).isPresent());
    }

    private RealtimeConnectionState register(WebSocketSession session) {
        return graph.registry().register(session);
    }

    private RealtimeConnectionState authenticate(WebSocketSession session) {
        RealtimeConnectionState state = register(session);
        state.authenticate(RealtimePrincipal.minecraft(TestServers.server("server", "admin@example.com")));
        return state;
    }
}
