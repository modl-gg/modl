package gg.modl.backend.realtime.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeOutboundExecutor;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.WebSocketSession;

class RealtimeServerHeartbeatEmitterTest {
    private static final long PLUGIN_INBOUND_LIVENESS_MILLIS = 75_000;
    private static final int HEARTBEATS_PER_WINDOW = 3;

    private final RealtimeProperties properties = new RealtimeProperties();
    private final List<Runnable> writes = new ArrayList<>();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC(),
        new RealtimeOutboundExecutor(writes::add, Runnable::run));
    private final RealtimeConnectionRegistry registry = graph.registry();
    private final RealtimeServerHeartbeatEmitter emitter = new RealtimeServerHeartbeatEmitter(properties, registry,
        new RealtimeCodec(properties, Clock.systemUTC()), graph.operations());

    @Test
    void threeHeartbeatsFitIntoThePluginWindowAndTheIdleTimeout() {
        assertThat(RealtimeServerHeartbeatEmitter.INTERVAL_MILLIS * HEARTBEATS_PER_WINDOW)
            .isLessThanOrEqualTo(PLUGIN_INBOUND_LIVENESS_MILLIS)
            .isLessThanOrEqualTo(properties.getIdleTimeoutMs());
    }

    @Test
    void sendsAHeartbeatToAnAuthenticatedConnection() throws Exception {
        WebSocketSession session = RealtimeSockets.open("authenticated");
        connect(session);

        emitter.emitHeartbeats();

        assertThat(sentTo(session)).extracting(RealtimeEnvelope::getPayloadCase)
            .containsExactly(RealtimeEnvelope.PayloadCase.HEARTBEAT);
    }

    @Test
    void aHeartbeatCarriesNoEventId() throws Exception {
        WebSocketSession session = RealtimeSockets.open("no-event-id");
        connect(session);

        emitter.emitHeartbeats();

        assertThat(sentTo(session)).singleElement().satisfies(envelope -> {
            assertThat(envelope.getEventId()).isEmpty();
            assertThat(envelope.getProtocolVersion()).isEqualTo(1);
        });
    }

    @Test
    void theSequenceAdvancesPerConnection() throws Exception {
        WebSocketSession session = RealtimeSockets.open("sequenced");
        connect(session);

        emitter.emitHeartbeats();
        emitter.emitHeartbeats();

        assertThat(sentTo(session)).extracting(envelope -> envelope.getHeartbeat().getSequence()).containsExactly(1L, 2L);
    }

    @Test
    void anUnauthenticatedATerminalAndADisabledConnectionGetNone() throws Exception {
        WebSocketSession unauthenticated = RealtimeSockets.open("unauthenticated");
        registry.register(unauthenticated);
        WebSocketSession terminal = RealtimeSockets.open("terminal");
        RealtimeConnectionState terminalState = connect(terminal);
        terminalState.markClosing();
        terminalState.markTerminal();
        emitter.emitHeartbeats();

        properties.setEnabled(false);
        WebSocketSession disabled = RealtimeSockets.open("disabled");
        connect(disabled);
        emitter.emitHeartbeats();

        runWrites();
        for (WebSocketSession session : List.of(unauthenticated, terminal, disabled)) {
            verify(session, never()).sendMessage(any());
        }
    }

    @Test
    void heartbeatsAreOnlyQueuedSoNoWriteCanHoldUpTheSweep() throws Exception {
        List<WebSocketSession> sessions = List.of(RealtimeSockets.open("first"), RealtimeSockets.open("second"),
            RealtimeSockets.open("third"));
        List<RealtimeConnectionState> states = sessions.stream().map(this::connect).toList();

        emitter.emitHeartbeats();

        assertThat(states).allSatisfy(state -> assertThat(state.outbox().queuedMessages()).isEqualTo(1));
        for (WebSocketSession session : sessions) {
            verify(session, never()).sendMessage(any());
        }
        runWrites();
        for (WebSocketSession session : sessions) {
            verify(session, times(1)).sendMessage(any(BinaryMessage.class));
        }
    }

    private RealtimeConnectionState connect(WebSocketSession session) {
        RealtimeConnectionState state = registry.register(session);
        state.authenticate(RealtimePrincipal.minecraft(TestServers.server("server", "admin@example.com")));
        return state;
    }

    private void runWrites() {
        List<Runnable> queued = List.copyOf(writes);
        writes.clear();
        queued.forEach(Runnable::run);
    }

    private List<RealtimeEnvelope> sentTo(WebSocketSession session) throws IOException {
        runWrites();
        ArgumentCaptor<BinaryMessage> sent = ArgumentCaptor.forClass(BinaryMessage.class);
        verify(session, atLeastOnce()).sendMessage(sent.capture());
        List<RealtimeEnvelope> envelopes = new ArrayList<>();
        for (BinaryMessage message : sent.getAllValues()) {
            envelopes.add(RealtimeEnvelope.parseFrom(message.getPayload().duplicate()));
        }
        return envelopes;
    }
}
