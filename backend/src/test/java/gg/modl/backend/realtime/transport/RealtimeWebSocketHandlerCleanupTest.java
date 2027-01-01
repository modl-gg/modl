package gg.modl.backend.realtime.transport;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.realtime.auth.RealtimeAuthenticator;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter.Admission;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import jakarta.websocket.Session;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.tomcat.websocket.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.standard.StandardWebSocketSession;

class RealtimeWebSocketHandlerCleanupTest {
    private static final int MORE_FRAMES_THAN_A_MEMBER_MAY_SEND_AT_ONCE = 1_000;
    private static final long DEFAULT_SEND_TIME_LIMIT_MILLIS = 10_000;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final RealtimeProperties properties = new RealtimeProperties();
    private final List<RealtimeConnectionClosedEvent> closed = new ArrayList<>();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, clock,
        new RealtimeOutboundExecutor(Runnable::run, Runnable::run), closed::add);
    private final NetworkHub hub = mock(NetworkHub.class);
    private final RealtimeWebSocketHandler handler = graph.handler(new RealtimeCodec(properties, clock),
        mock(RealtimeAuthenticator.class), mock(RealtimeTopicAuthorizer.class), hub);

    @Test
    void transportErrorRecordsFailureAndNormalCleanupOnce() throws Exception {
        allowOneMessagePerMinute();
        WebSocketSession session = RealtimeSockets.open("transport-error");
        when(session.isOpen()).thenReturn(true, true, false);
        RealtimeConnectionState state = graph.registry().register(session);
        graph.rateLimiter().tryAcquire(state);

        handler.handleTransportError(session, new IllegalStateException("broken transport"));
        assertThat(graph.registry().get(session)).isEmpty();
        handler.afterConnectionClosed(session, CloseStatus.SERVER_ERROR);

        verify(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();
        assertThat(realtimeEventCount(graph.meters(), "transport_error")).isEqualTo(1);
        assertThat(realtimeEventCount(graph.meters(), "disconnect")).isEqualTo(1);
        assertThat(closed).singleElement().satisfies(event -> assertThat(event.state()).isSameAs(state));
    }

    @Test
    void transportErrorCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        allowOneMessagePerMinute();
        WebSocketSession session = RealtimeSockets.open("transport-error-close-throws");
        when(session.isOpen()).thenReturn(true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        RealtimeConnectionState state = graph.registry().register(session);
        graph.rateLimiter().tryAcquire(state);

        handler.handleTransportError(session, new IllegalStateException("broken transport"));

        assertThat(graph.registry().get(session)).isEmpty();
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();
        assertThat(realtimeEventCount(graph.meters(), "transport_error")).isEqualTo(1);
        assertThat(realtimeEventCount(graph.meters(), "disconnect")).isEqualTo(1);
    }

    @Test
    void frameAfterFatalCloseDoesNotReregisterSameSession() throws Exception {
        WebSocketSession session = RealtimeSockets.open("terminal-frame");
        doThrow(new IOException("stalled close")).when(session).close(RealtimeWebSocketHandler.TRANSPORT_FAILURE);
        RealtimeConnectionState state = connectMember(session);

        handler.handleTransportError(session, new IllegalStateException("broken transport"));
        handler.handleBinaryMessage(session, heartbeat());

        assertThat(graph.registry().get(session)).containsSame(state);
        assertThat(state.isClosing()).isTrue();
        assertThat(graph.registry().isTerminal(session)).isTrue();
    }

    @Test
    void closeFailureLeavesOpenTerminalSessionManaged() throws Exception {
        allowOneMessagePerMinute();
        WebSocketSession session = RealtimeSockets.open("close-throws-open");
        doThrow(new IOException("stalled close")).when(session).close(CloseStatus.SERVER_ERROR);
        RealtimeConnectionState state = graph.registry().register(session);
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();

        assertThat(graph.operations().requestClose(session, state, CloseStatus.SERVER_ERROR, "transport_error")).isFalse();

        assertThat(graph.registry().get(session)).containsSame(state);
        assertThat(state.isClosing()).isTrue();
        assertThat(graph.registry().isTerminal(session)).isTrue();
        assertThat(graph.rateLimiter().tryAcquire(state)).isFalse();
    }

    @Test
    void closeFailureCleansUpWhenSessionIsClosedAfterFailure() throws Exception {
        allowOneMessagePerMinute();
        WebSocketSession session = RealtimeSockets.open("close-throws-closed");
        when(session.isOpen()).thenReturn(true, false);
        doThrow(new IOException("stalled close")).when(session).close(CloseStatus.SERVER_ERROR);
        RealtimeConnectionState state = graph.registry().register(session);
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();

        assertThat(graph.operations().requestClose(session, state, CloseStatus.SERVER_ERROR, "transport_error")).isTrue();

        assertThat(graph.registry().get(session)).isEmpty();
        assertThat(graph.registry().isTerminal(session)).isTrue();
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();
    }

    @Test
    void clientHeartbeatOnlyUpdatesStateWithoutEcho() throws Exception {
        WebSocketSession session = RealtimeSockets.open("heartbeat");
        RealtimeConnectionState state = connectMember(session);
        clock.advance(Duration.ofSeconds(30));

        handler.handleBinaryMessage(session, heartbeat());

        assertThat(state.getLastHeartbeat()).isEqualTo(clock.instant());
        verify(session, never()).sendMessage(any());
    }

    @Test
    void aClosedConnectionLeavesNoUsedUpBudgetBehind() throws Exception {
        WebSocketSession session = RealtimeSockets.open("flooding");
        RealtimeConnectionState state = connectMember(session);
        for (int frame = 0; frame < MORE_FRAMES_THAN_A_MEMBER_MAY_SEND_AT_ONCE; frame++) {
            handler.handleBinaryMessage(session, heartbeat());
        }
        assertThat(graph.pluginBudget().admit(state)).isNotEqualTo(PluginInboundBudget.Verdict.ADMIT);

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        assertThat(graph.pluginBudget().admit(state)).isEqualTo(PluginInboundBudget.Verdict.ADMIT);
    }

    @Test
    void unauthenticatedSlotReleasedOnConnectionClose() {
        properties.setMaxUnauthenticatedConnections(1);
        properties.setMaxUnauthenticatedConnectionsPerIp(1);
        graph.connectionLimiter().tryAcquire("9.9.9.9");
        assertThat(graph.connectionLimiter().tryAcquire("9.9.9.9")).isEqualTo(Admission.REJECTED_PER_IP);
        WebSocketSession session = RealtimeSockets.open("slot-release");
        session.getAttributes().put(RealtimeSessionAttributes.UNAUTHENTICATED_SLOT, new RealtimeUnauthenticatedSlot("9.9.9.9"));
        graph.registry().register(session);

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        assertThat(graph.connectionLimiter().tryAcquire("9.9.9.9")).isEqualTo(Admission.ADMITTED);
    }

    @Test
    void anUpgradeThatNeverOpensGivesItsSlotBack() {
        properties.setMaxUnauthenticatedConnections(1);
        RealtimeUnauthenticatedSlot aborted = new RealtimeUnauthenticatedSlot("9.9.9.9");
        graph.connectionLimiter().tryAcquire("9.9.9.9");
        graph.connectionLimiter().expectToOpen(aborted);
        assertThat(graph.connectionLimiter().tryAcquire("8.8.8.8")).isEqualTo(Admission.REJECTED_GLOBAL);

        clock.advance(Duration.ofSeconds(properties.getHandshakeTimeoutSeconds()));

        assertThat(graph.connectionLimiter().tryAcquire("8.8.8.8")).isEqualTo(Admission.ADMITTED);
        aborted.releaseOnce(graph.connectionLimiter());
        assertThat(graph.connectionLimiter().tryAcquire("9.9.9.9")).isEqualTo(Admission.REJECTED_GLOBAL);
    }

    @Test
    void theOldestConnectionBeforeSignInGivesWayToANewOne() throws Exception {
        properties.setMaxUnauthenticatedConnections(2);
        WebSocketSession oldest = openBeforeSignIn("oldest", "9.9.9.9");
        WebSocketSession newer = openBeforeSignIn("newer", "9.9.9.8");

        clock.advance(Duration.ofSeconds(properties.getHandshakeTimeoutSeconds()));
        assertThat(graph.connectionLimiter().tryAcquire("8.8.8.8")).isEqualTo(Admission.ADMITTED);

        verify(oldest, timeout(5_000)).close(RealtimeSessionOperations.OVERLOADED);
        verify(newer, never()).close(any(CloseStatus.class));
    }

    private WebSocketSession openBeforeSignIn(String id, String address) throws Exception {
        RealtimeUnauthenticatedSlot slot = new RealtimeUnauthenticatedSlot(address);
        assertThat(graph.connectionLimiter().tryAcquire(address)).isEqualTo(Admission.ADMITTED);
        graph.connectionLimiter().expectToOpen(slot);
        WebSocketSession session = RealtimeSockets.open(id);
        session.getAttributes().put(RealtimeSessionAttributes.UNAUTHENTICATED_SLOT, slot);
        handler.afterConnectionEstablished(session);
        return session;
    }

    @Test
    void aWriteToAStoppedReaderGivesUpAfterTheSendTimeLimit() throws Exception {
        Map<String, Object> userProperties = new HashMap<>();
        Session socket = mock(Session.class);
        when(socket.getUserProperties()).thenReturn(userProperties);
        StandardWebSocketSession session = new StandardWebSocketSession(new HttpHeaders(), new HashMap<>(), null, null);
        session.initializeNativeSession(socket);

        handler.afterConnectionEstablished(session);

        assertThat(userProperties).containsExactly(
            Map.entry(Constants.BLOCKING_SEND_TIMEOUT_PROPERTY, DEFAULT_SEND_TIME_LIMIT_MILLIS));
    }

    private void allowOneMessagePerMinute() {
        properties.setInboundRateLimitMessages(1);
        properties.setInboundRateLimitWindowSeconds(60);
    }

    private RealtimeConnectionState connectMember(WebSocketSession session) {
        RealtimeConnectionState state = graph.registry().register(session);
        state.authenticate(RealtimePrincipal.minecraft(TestServers.server("server", "admin@example.com"), "lobby-instance",
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "k1", "lobby"), ServerRole.SERVER_ROLE_MEMBER, "lobby", "3.0.0"));
        return state;
    }

    private static BinaryMessage heartbeat() {
        return new BinaryMessage(RealtimeEnvelope.newBuilder()
            .setProtocolVersion(1)
            .setHeartbeat(Heartbeat.newBuilder().setSequence(12))
            .build()
            .toByteArray());
    }
}
