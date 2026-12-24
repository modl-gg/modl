package gg.modl.backend.realtime.schedule;

import gg.modl.backend.support.TestServers;
import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeOutboundExecutor;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.MutableClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeHeartbeatSweeperTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));

    @Test
    void clearsRateLimitWindowWhenRemovingClosedSession() {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { }),
            metrics,
            new RealtimeSessionOperations(registry, new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { }), metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("closed", false);
        RealtimeConnectionState state = registry.register(session);
        rateLimiter.tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(rateLimiter.tryAcquire(state));
    }

    @Test
    void heartbeatTimeoutUsesNormalCleanup() throws Exception {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("timeout", true);
        when(session.isOpen()).thenReturn(true, true, false);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        clock.advance(Duration.ofSeconds(61));
        rateLimiter.tryAcquire(state);

        sweeper.closeTimedOutSessions();

        verify(session).close(RealtimeHeartbeatSweeper.HEARTBEAT_TIMEOUT);
        assertTrue(registry.get(session).isEmpty());
        assertEquals(1.0, realtimeEventCount(meterRegistry, "timeout_close"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "disconnect"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reconnect_close", "reason", "heartbeat_timeout"));
    }

    @Test
    void aHeartbeatRecordedOnTheSameClockKeepsTheSessionOpen() throws Exception {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("heartbeating", true);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        clock.advance(Duration.ofSeconds(59));
        state.recordHeartbeat();
        clock.advance(Duration.ofSeconds(59));

        sweeper.closeTimedOutSessions();

        verify(session, never()).close(any(CloseStatus.class));
        assertTrue(registry.get(session).isPresent());
    }

    @Test
    void unauthenticatedHandshakeTimeoutUsesNormalCleanup() throws Exception {
        RealtimeProperties properties = properties();
        properties.setHandshakeTimeoutSeconds(5);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("unauthenticated", true);
        when(session.isOpen()).thenReturn(true, true, false);
        RealtimeConnectionState state = registry.register(session);
        clock.advance(Duration.ofSeconds(6));
        rateLimiter.tryAcquire(state);

        sweeper.closeTimedOutSessions();

        verify(session).close(RealtimeHeartbeatSweeper.HANDSHAKE_TIMEOUT);
        assertTrue(registry.get(session).isEmpty());
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "handshake_timeout"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "disconnect"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reconnect_close", "reason", "handshake_timeout"));
    }

    @Test
    void heartbeatTimeoutCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("timeout-close-throws", true);
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(RealtimeHeartbeatSweeper.HEARTBEAT_TIMEOUT);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        clock.advance(Duration.ofSeconds(61));
        rateLimiter.tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(registry.get(session).isEmpty());
        assertTrue(rateLimiter.tryAcquire(state));
    }

    @Test
    void handshakeTimeoutCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        RealtimeProperties properties = properties();
        properties.setHandshakeTimeoutSeconds(5);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("handshake-close-throws", true);
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(RealtimeHeartbeatSweeper.HANDSHAKE_TIMEOUT);
        RealtimeConnectionState state = registry.register(session);
        clock.advance(Duration.ofSeconds(6));
        rateLimiter.tryAcquire(state);

        sweeper.closeTimedOutSessions();

        assertTrue(registry.get(session).isEmpty());
        assertTrue(rateLimiter.tryAcquire(state));
    }

    @Test
    void unauthenticatedFreshSessionIsLeftOpen() throws Exception {
        RealtimeProperties properties = properties();
        properties.setHandshakeTimeoutSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { }),
            metrics,
            new RealtimeSessionOperations(registry, new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { }), metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("fresh", true);
        registry.register(session);

        sweeper.closeTimedOutSessions();

        verify(session, never()).close(any(CloseStatus.class));
        assertTrue(registry.get(session).isPresent());
    }

    @Test
    void forceEvictsTerminalSessionWedgedOpenPastGrace() {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("wedged-open", true);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        rateLimiter.tryAcquire(state);
        state.markTerminal();
        clock.advance(Duration.ofMillis(properties.getTerminalGraceMs() + 1));

        sweeper.closeTimedOutSessions();

        assertTrue(registry.get(session).isEmpty());
        assertTrue(rateLimiter.tryAcquire(state));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "reject", "reason", "terminal_force_evict"));
    }

    @Test
    void freshTerminalSessionIsNotForceEvicted() {
        RealtimeProperties properties = properties();
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, clock);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(clock), metrics, event -> { });
        RealtimeHeartbeatSweeper sweeper = new RealtimeHeartbeatSweeper(
            properties,
            registry,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            clock
        );
        WebSocketSession session = session("fresh-terminal", true);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        state.markTerminal();

        sweeper.closeTimedOutSessions();

        assertTrue(registry.get(session).isPresent());
    }

    private RealtimeProperties properties() {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setEnabled(true);
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        properties.setHeartbeatTimeoutSeconds(60);
        return properties;
    }

    private WebSocketSession session(String id, boolean open) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(open);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return session;
    }

    private Server server() {
        Server server = TestServers.server("server", "admin@example.com");
        server.setId("server-id");
        return server;
    }
}
