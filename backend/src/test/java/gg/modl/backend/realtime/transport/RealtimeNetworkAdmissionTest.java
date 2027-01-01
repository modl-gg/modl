package gg.modl.backend.realtime.transport;

import static gg.modl.backend.realtime.support.RealtimeEventCounters.realtimeEventCount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.realtime.auth.RealtimeAuthenticationException;
import gg.modl.backend.realtime.auth.RealtimeAuthenticator;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.ClientHello;
import gg.modl.proto.modl.v1.ClientKind;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Subscribe;
import gg.modl.proto.modl.v1.Topic;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

class RealtimeNetworkAdmissionTest {
    private static final int FLOOD = 500;
    private static final int UNKNOWN_TOPICS = 60_000;
    private static final int UNKNOWN_TOPIC = 127;

    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC());
    private final RealtimeConnectionRegistry registry = graph.registry();
    private final RealtimeAuthenticator authenticator = mock(RealtimeAuthenticator.class);
    private final RealtimeTopicAuthorizer topicAuthorizer = mock(RealtimeTopicAuthorizer.class);
    private final NetworkHub hub = mock(NetworkHub.class);
    private final RealtimePrincipal member = RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"),
        "lobby-instance", MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "k1", "lobby"), ServerRole.SERVER_ROLE_MEMBER,
        "lobby", "3.0.0");
    private final RealtimeWebSocketHandler handler = graph.handler(new RealtimeCodec(properties, Clock.systemUTC()), authenticator,
        topicAuthorizer, hub);

    @BeforeEach
    void setUp() throws Exception {
        properties.setEnabled(true);
        when(authenticator.authenticate(any(), any(), any())).thenReturn(member);
        when(topicAuthorizer.canSubscribe(any(), any())).thenReturn(true);
    }

    @Test
    void aRefusedMemberIsClosedBeforeItIsGreetedSubscribedOrRegistered() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("full");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenReturn(NetworkHub.Admission.NETWORK_FULL);

        handler.handleBinaryMessage(socket, hello());

        assertThat(state.isAuthenticated()).isFalse();
        assertThat(state.isSubscribedTo(Topic.TOPIC_NETWORK_MODERATION)).isFalse();
        assertThat(payloadsSentTo(socket)).doesNotContain(RealtimeEnvelope.PayloadCase.SERVER_HELLO);
        ArgumentCaptor<CloseStatus> closed = ArgumentCaptor.forClass(CloseStatus.class);
        verify(socket).close(closed.capture());
        assertThat(closed.getValue().getCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_OVERLOADED.getNumber());
        verify(hub, never()).welcome(any());
    }

    @Test
    void anAccountWithTooManyOpenPanelsIsRefusedAndOthersAreNot() throws Exception {
        properties.setMaxConnectionsPerAccount(1);
        when(authenticator.authenticate(any(), any(), any())).thenReturn(panel("helper@example.com", "first"),
            panel("helper@example.com", "second"), panel("admin@example.com", "third"));
        WebSocketSession first = RealtimeSockets.open("first");
        WebSocketSession second = RealtimeSockets.open("second");
        WebSocketSession other = RealtimeSockets.open("other");
        for (WebSocketSession socket : List.of(first, second, other)) {
            registry.register(socket);
            handler.handleBinaryMessage(socket, hello());
        }

        assertThat(payloadsSentTo(first)).containsExactly(RealtimeEnvelope.PayloadCase.SERVER_HELLO);
        assertThat(payloadsSentTo(second)).containsExactly(RealtimeEnvelope.PayloadCase.ERROR);
        assertThat(closeCodeOf(second)).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_OVERLOADED.getNumber());
        assertThat(payloadsSentTo(other)).containsExactly(RealtimeEnvelope.PayloadCase.SERVER_HELLO);
    }

    private static RealtimePrincipal panel(String email, String sessionId) {
        return RealtimePrincipal.panel(TestServers.server("Server", "owner@example.com"), email, sessionId);
    }

    @Test
    void aMemberWhoseSocketClosedDuringTheHandshakeIsNeitherAuthenticatedNorAnswered() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("gone");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenReturn(NetworkHub.Admission.CLOSED);

        handler.handleBinaryMessage(socket, hello());

        assertThat(state.isAuthenticated()).isFalse();
        assertThat(payloadsSentTo(socket)).isEmpty();
        assertThat(realtimeEventCount(graph.meters(), "reject")).isZero();
        verify(socket, never()).close(any());
        verify(hub, never()).welcome(any());
    }

    @Test
    void anAdmittedMemberIsWelcomedOnlyAfterItsServerHello() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("admitted");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenAnswer(call -> {
            assertThat(state.isAuthenticated()).isFalse();
            return NetworkHub.Admission.ADMITTED;
        });

        handler.handleBinaryMessage(socket, hello());

        assertThat(state.isAuthenticated()).isTrue();
        assertThat(payloadsSentTo(socket)).containsExactly(RealtimeEnvelope.PayloadCase.SERVER_HELLO);
        verify(hub).welcome(state);
    }

    @Test
    void aPluginWithoutItsVersionIsClosedAsAnUnsupportedProtocol() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("unversioned");
        RealtimeConnectionState state = registry.register(socket);
        when(authenticator.authenticate(any(), any(), any())).thenThrow(RealtimeAuthenticationException.pluginVersionRequired());

        handler.handleBinaryMessage(socket, hello());

        assertThat(state.isAuthenticated()).isFalse();
        assertThat(payloadsSentTo(socket)).containsExactly(RealtimeEnvelope.PayloadCase.ERROR);
        assertThat(closeCodeOf(socket)).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_UNSUPPORTED_PROTOCOL.getNumber());
        verify(hub, never()).admit(any(), any(), any());
    }

    @Test
    void anIncompatiblePluginIsClosedWithTheVersionMismatchCode() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("incompatible");
        registry.register(socket);
        when(authenticator.authenticate(any(), any(), any()))
            .thenThrow(RealtimeAuthenticationException.versionMismatch("Version mismatch: modl server 3.1.0", "3.1.0"));

        handler.handleBinaryMessage(socket, hello());

        assertThat(closeCodeOf(socket)).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH.getNumber());
    }

    @Test
    void theHubLearnsThatAMessageOfAWelcomedServerWasDropped() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("flooding");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenReturn(NetworkHub.Admission.ADMITTED);
        handler.handleBinaryMessage(socket, hello());
        verify(hub, never()).messageDropped(any());

        for (int message = 0; message < FLOOD; message++) {
            handler.handleBinaryMessage(socket, heartbeat());
        }

        verify(hub, atLeastOnce()).messageDropped(state);
    }

    @Test
    void unknownTopicsAreCountedOncePerMessageAndARepeatedTopicIsAuthorizedOnce() throws Exception {
        WebSocketSession socket = RealtimeSockets.open("flooding-topics");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenReturn(NetworkHub.Admission.ADMITTED);
        handler.handleBinaryMessage(socket, hello());
        Subscribe.Builder subscribe = Subscribe.newBuilder()
            .addTopics(Topic.TOPIC_MINECRAFT_PUNISHMENTS)
            .addTopics(Topic.TOPIC_MINECRAFT_PUNISHMENTS);
        for (int topic = 0; topic < UNKNOWN_TOPICS; topic++) {
            subscribe.addTopicsValue(UNKNOWN_TOPIC);
        }

        handler.handleBinaryMessage(socket, new BinaryMessage(RealtimeEnvelope.newBuilder()
            .setProtocolVersion(properties.getProtocolVersion())
            .setSubscribe(subscribe)
            .build()
            .toByteArray()));

        assertThat(realtimeEventCount(graph.meters(), "topic_auth_failure", "phase", "subscribe")).isEqualTo(1);
        verify(topicAuthorizer).canSubscribe(member, Topic.TOPIC_MINECRAFT_PUNISHMENTS);
        assertThat(state.getSubscriptions())
            .containsExactlyInAnyOrder(Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_MINECRAFT_PUNISHMENTS);
        verify(socket, never()).close(any());
    }

    private BinaryMessage heartbeat() {
        return new BinaryMessage(RealtimeEnvelope.newBuilder()
            .setProtocolVersion(properties.getProtocolVersion())
            .setHeartbeat(Heartbeat.newBuilder().setSequence(1))
            .build()
            .toByteArray());
    }

    private static int closeCodeOf(WebSocketSession socket) throws Exception {
        ArgumentCaptor<CloseStatus> closed = ArgumentCaptor.forClass(CloseStatus.class);
        verify(socket).close(closed.capture());
        return closed.getValue().getCode();
    }

    private BinaryMessage hello() {
        return new BinaryMessage(RealtimeEnvelope.newBuilder()
            .setProtocolVersion(properties.getProtocolVersion())
            .setClientHello(ClientHello.newBuilder()
                .setClientKind(ClientKind.CLIENT_KIND_MINECRAFT_PLUGIN)
                .setProtocolVersion(properties.getProtocolVersion())
                .setServerRole(ServerRole.SERVER_ROLE_MEMBER)
                .addSupportedTopics(Topic.TOPIC_NETWORK_MODERATION))
            .build()
            .toByteArray());
    }

    private static List<RealtimeEnvelope.PayloadCase> payloadsSentTo(WebSocketSession socket) throws Exception {
        ArgumentCaptor<WebSocketMessage<?>> sent = ArgumentCaptor.captor();
        verify(socket, atLeast(0)).sendMessage(sent.capture());
        List<RealtimeEnvelope.PayloadCase> payloads = new ArrayList<>();
        for (WebSocketMessage<?> message : sent.getAllValues()) {
            if (message instanceof BinaryMessage binary) {
                payloads.add(RealtimeEnvelope.parseFrom(binary.getPayload().duplicate()).getPayloadCase());
            }
        }
        return payloads;
    }
}
