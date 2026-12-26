package gg.modl.backend.realtime.lifecycle;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReconnectAction;
import gg.modl.proto.modl.v1.ReconnectReason;
import java.io.IOException;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeDeployDrainManagerTest {
    private static final CloseStatus DEPLOY_DRAIN =
        new CloseStatus(RealtimeCloseCode.REALTIME_CLOSE_CODE_DEPLOY_DRAIN.getNumber(), "Realtime deploy drain");

    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC());
    private final RealtimeDeployDrainManager manager = new RealtimeDeployDrainManager(graph.registry(), graph.cleanup(),
        new RealtimeCodec(properties, Clock.systemUTC()), graph.operations());

    @Test
    void deployDrainSendsReconnectAdviceAndClosesWithTheDeployDrainCode() throws Exception {
        properties.setDeployDrainRetryAfterMs(7000);
        WebSocketSession session = RealtimeSockets.open("deploy-drain");
        when(session.isOpen()).thenReturn(true, true, true, false);
        graph.registry().register(session);

        manager.drainForDeploy();

        ArgumentCaptor<BinaryMessage> sent = ArgumentCaptor.forClass(BinaryMessage.class);
        verify(session).sendMessage(sent.capture());
        RealtimeEnvelope envelope = RealtimeEnvelope.parseFrom(sent.getValue().getPayload().duplicate());
        assertThat(envelope.getReconnectAdvice().getReason()).isEqualTo(ReconnectReason.RECONNECT_REASON_DEPLOYMENT);
        assertThat(envelope.getReconnectAdvice().getAction()).isEqualTo(ReconnectAction.RECONNECT_ACTION_RECONNECT);
        assertThat(envelope.getReconnectAdvice().getRetryAfterMs()).isEqualTo(7000);
        verify(session).close(DEPLOY_DRAIN);
        assertThat(graph.registry().get(session)).isEmpty();
        assertThat(realtimeEventCount(graph.meters(), "reconnect_close", "reason", "deploy_drain")).isEqualTo(1);
    }

    @Test
    void deployDrainCleansUpWhenCloseThrowsAfterSessionCloses() throws Exception {
        properties.setInboundRateLimitMessages(1);
        WebSocketSession session = RealtimeSockets.open("deploy-drain-close-throws");
        when(session.isOpen()).thenReturn(true, true, true, false);
        doThrow(new IOException("stalled close")).when(session).close(DEPLOY_DRAIN);
        RealtimeConnectionState state = graph.registry().register(session);
        graph.rateLimiter().tryAcquire(state);

        manager.drainForDeploy();

        assertThat(graph.registry().get(session)).isEmpty();
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();
    }

    @Test
    void deployDrainCleansUpClosedSessionsWithoutSendingAdvice() throws Exception {
        properties.setInboundRateLimitMessages(1);
        WebSocketSession session = RealtimeSockets.socket("closed", false);
        RealtimeConnectionState state = graph.registry().register(session);
        graph.rateLimiter().tryAcquire(state);

        manager.drainForDeploy();

        verify(session).isOpen();
        verify(session, never()).sendMessage(any());
        assertThat(graph.rateLimiter().tryAcquire(state)).isTrue();
    }
}
