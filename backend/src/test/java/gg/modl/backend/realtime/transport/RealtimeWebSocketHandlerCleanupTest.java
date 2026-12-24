package gg.modl.backend.realtime.transport;

import gg.modl.backend.support.TestServers;
import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.realtime.auth.RealtimeAuthenticator;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter;
import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter.Admission;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeWebSocketHandlerCleanupTest {

    @Test
    void transportErrorRecordsFailureAndNormalCleanupOnce() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeWebSocketHandler handler = new RealtimeWebSocketHandler(
            properties,
            mock(RealtimeCodec.class),
            mock(RealtimeAuthenticator.class),
            mock(RealtimeTopicAuthorizer.class),
            registry,
            rateLimiter,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeUnauthenticatedConnectionLimiter(properties),
            new PluginInboundBudget(Clock.systemUTC()),
            mock(NetworkHub.class)
        );
        WebSocketSession session = session("transport-error");
        when(session.isOpen()).thenReturn(true, true, false);
        RealtimeConnectionState state = registry.register(session);
        rateLimiter.tryAcquire(state);

        handler.handleTransportError(session, new IllegalStateException("broken transport"));
        assertTrue(registry.get(session).isEmpty());
        handler.afterConnectionClosed(session, CloseStatus.SERVER_ERROR);

        verify(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        assertTrue(rateLimiter.tryAcquire(state));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "transport_error"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "disconnect"));
    }

    @Test
    void transportErrorCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        RealtimeMetrics metrics = new RealtimeMetrics(meterRegistry);
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeWebSocketHandler handler = new RealtimeWebSocketHandler(
            properties,
            mock(RealtimeCodec.class),
            mock(RealtimeAuthenticator.class),
            mock(RealtimeTopicAuthorizer.class),
            registry,
            rateLimiter,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeUnauthenticatedConnectionLimiter(properties),
            new PluginInboundBudget(Clock.systemUTC()),
            mock(NetworkHub.class)
        );
        WebSocketSession session = session("transport-error-close-throws");
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new java.io.IOException("stalled close")).when(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        RealtimeConnectionState state = registry.register(session);
        rateLimiter.tryAcquire(state);

        handler.handleTransportError(session, new IllegalStateException("broken transport"));

        assertTrue(registry.get(session).isEmpty());
        assertTrue(rateLimiter.tryAcquire(state));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "transport_error"));
        assertEquals(1.0, realtimeEventCount(meterRegistry, "disconnect"));
    }

    @Test
    void frameAfterFatalCloseDoesNotReregisterSameSession() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setEnabled(true);
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeWebSocketHandler handler = new RealtimeWebSocketHandler(
            properties,
            new RealtimeCodec(properties, Clock.systemUTC()),
            mock(RealtimeAuthenticator.class),
            mock(RealtimeTopicAuthorizer.class),
            registry,
            rateLimiter,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeUnauthenticatedConnectionLimiter(properties),
            new PluginInboundBudget(Clock.systemUTC()),
            mock(NetworkHub.class)
        );
        WebSocketSession session = session("terminal-frame");
        doThrow(new java.io.IOException("stalled close")).when(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));

        handler.handleTransportError(session, new IllegalStateException("broken transport"));
        handler.handleBinaryMessage(session, new BinaryMessage(RealtimeEnvelope.newBuilder()
            .setProtocolVersion(1)
            .setHeartbeat(Heartbeat.newBuilder().setSequence(13))
            .build()
            .toByteArray()));

        assertSame(state, registry.get(session).orElseThrow());
        assertTrue(state.isClosing());
        assertTrue(registry.isTerminal(session));
    }

    @Test
    void closeFailureLeavesOpenTerminalSessionManaged() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeSessionOperations sessionOperations = new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run));
        WebSocketSession session = session("close-throws-open");
        doThrow(new java.io.IOException("stalled close")).when(session).close(CloseStatus.SERVER_ERROR);
        RealtimeConnectionState state = registry.register(session);
        assertTrue(rateLimiter.tryAcquire(state));

        assertFalse(sessionOperations.requestClose(session, state, CloseStatus.SERVER_ERROR, "transport_error"));

        assertSame(state, registry.get(session).orElseThrow());
        assertTrue(state.isClosing());
        assertTrue(registry.isTerminal(session));
        assertFalse(rateLimiter.tryAcquire(state));
    }

    @Test
    void closeFailureCleansUpWhenSessionIsClosedAfterFailure() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeSessionOperations sessionOperations = new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run));
        WebSocketSession session = session("close-throws-closed");
        when(session.isOpen()).thenReturn(true, false);
        doThrow(new java.io.IOException("stalled close")).when(session).close(CloseStatus.SERVER_ERROR);
        RealtimeConnectionState state = registry.register(session);
        assertTrue(rateLimiter.tryAcquire(state));

        assertTrue(sessionOperations.requestClose(session, state, CloseStatus.SERVER_ERROR, "transport_error"));

        assertTrue(registry.get(session).isEmpty());
        assertTrue(registry.isTerminal(session));
        assertTrue(rateLimiter.tryAcquire(state));
    }

    @Test
    void clientHeartbeatOnlyUpdatesStateWithoutEcho() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setEnabled(true);
        properties.setInboundRateLimitMessages(10);
        properties.setInboundRateLimitWindowSeconds(60);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeWebSocketHandler handler = new RealtimeWebSocketHandler(
            properties,
            new RealtimeCodec(properties, Clock.systemUTC()),
            mock(RealtimeAuthenticator.class),
            mock(RealtimeTopicAuthorizer.class),
            registry,
            rateLimiter,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeUnauthenticatedConnectionLimiter(properties),
            new PluginInboundBudget(Clock.systemUTC()),
            mock(NetworkHub.class)
        );
        WebSocketSession session = session("heartbeat");
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(server()));
        RealtimeEnvelope envelope = RealtimeEnvelope.newBuilder()
            .setProtocolVersion(1)
            .setHeartbeat(Heartbeat.newBuilder().setSequence(12))
            .build();

        handler.handleBinaryMessage(session, new BinaryMessage(envelope.toByteArray()));

        verify(session, never()).sendMessage(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void unauthenticatedSlotReleasedOnConnectionClose() {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setMaxUnauthenticatedConnections(1);
        properties.setMaxUnauthenticatedConnectionsPerIp(1);
        RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics, event -> { });
        RealtimeUnauthenticatedConnectionLimiter connectionLimiter = new RealtimeUnauthenticatedConnectionLimiter(properties);
        RealtimeWebSocketHandler handler = new RealtimeWebSocketHandler(
            properties,
            mock(RealtimeCodec.class),
            mock(RealtimeAuthenticator.class),
            mock(RealtimeTopicAuthorizer.class),
            registry,
            rateLimiter,
            cleanup,
            metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            connectionLimiter,
            new PluginInboundBudget(Clock.systemUTC()),
            mock(NetworkHub.class)
        );

        connectionLimiter.tryAcquire("9.9.9.9");
        assertEquals(Admission.REJECTED_PER_IP, connectionLimiter.tryAcquire("9.9.9.9"));

        WebSocketSession session = session("slot-release");
        session.getAttributes().put(RealtimeSessionAttributes.UNAUTHENTICATED_SLOT, new RealtimeUnauthenticatedSlot("9.9.9.9"));
        registry.register(session);

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        assertEquals(Admission.ADMITTED, connectionLimiter.tryAcquire("9.9.9.9"));
    }

    private Server server() {
        Server server = TestServers.server("server", "admin@example.com");
        server.setId("server-id");
        return server;
    }

    private WebSocketSession session(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        when(session.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return session;
    }
}
