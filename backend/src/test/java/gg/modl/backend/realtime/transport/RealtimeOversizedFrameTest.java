package gg.modl.backend.realtime.transport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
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
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.ClientHello;
import gg.modl.proto.modl.v1.ClientKind;
import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

class RealtimeOversizedFrameTest {
    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(properties, Clock.systemUTC());
    private final RealtimeAuthenticator authenticator = mock(RealtimeAuthenticator.class);
    private final RealtimeTopicAuthorizer topicAuthorizer = mock(RealtimeTopicAuthorizer.class);
    private final NetworkHub hub = mock(NetworkHub.class);
    private final RealtimePrincipal member = RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"),
        "lobby-instance", new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "k1", "lobby"), ServerRole.SERVER_ROLE_MEMBER,
        "lobby", "3.0.0");
    private RealtimeWebSocketHandler handler;

    @BeforeEach
    void setUp() throws Exception {
        properties.setEnabled(true);
        RealtimeMessageRateLimiter rateLimiter = new RealtimeMessageRateLimiter(properties, Clock.systemUTC());
        RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, new PluginInboundBudget(Clock.systemUTC()), metrics,
            event -> { });
        handler = new RealtimeWebSocketHandler(properties, new RealtimeCodec(properties, Clock.systemUTC()), authenticator, topicAuthorizer, registry,
            rateLimiter, cleanup, metrics,
            new RealtimeSessionOperations(registry, cleanup, metrics, new RealtimeOutboundExecutor(Runnable::run, Runnable::run)),
            new RealtimeUnauthenticatedConnectionLimiter(properties), new PluginInboundBudget(Clock.systemUTC()), hub);
        when(authenticator.authenticate(any(), any(), any())).thenReturn(member);
        when(topicAuthorizer.canSubscribe(any(), any())).thenReturn(true);
    }

    @Test
    void theHandlerReceivesMessagesInPartsSoTheContainerNeverClosesForSize() {
        assertThat(handler.supportsPartialMessages()).isTrue();
    }

    @Test
    void aFrameLargerThanTheLimitClosesWithFrameTooLargeAndAnErrorFrame() throws Exception {
        WebSocketSession socket = socket("oversized");
        registry.register(socket);
        int max = properties.getMaxFrameBytes();

        handler.handleBinaryMessage(socket, part(max, false));
        assertThat(sentTo(socket)).isEmpty();
        handler.handleBinaryMessage(socket, part(70_000 - max, true));

        assertThat(sentTo(socket)).singleElement().satisfies(envelope -> {
            assertThat(envelope.getPayloadCase()).isEqualTo(RealtimeEnvelope.PayloadCase.ERROR);
            assertThat(envelope.getError().getCode()).isEqualTo(ErrorCode.ERROR_CODE_INVALID_MESSAGE);
        });
        assertThat(closeStatus(socket).getCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_FRAME_TOO_LARGE.getNumber());
        assertThat(closeStatus(socket).getReason()).isEqualTo("Realtime frame is too large");
    }

    @Test
    void theRestOfAHugeFrameIsIgnoredOnceTheConnectionCloses() throws Exception {
        WebSocketSession socket = socket("huge");
        registry.register(socket);
        int max = properties.getMaxFrameBytes();

        for (int index = 0; index < 30; index++) {
            handler.handleBinaryMessage(socket, part(max, false));
        }
        handler.handleBinaryMessage(socket, part(1, true));

        assertThat(sentTo(socket)).hasSize(1);
        assertThat(closeStatus(socket).getCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_FRAME_TOO_LARGE.getNumber());
    }

    @Test
    void aMessageDeliveredInPartsWithinTheLimitIsHandledWhole() throws Exception {
        WebSocketSession socket = socket("parts");
        RealtimeConnectionState state = registry.register(socket);
        when(hub.admit(same(socket), same(state), same(member))).thenReturn(NetworkHub.Admission.ADMITTED);
        byte[] hello = hello();
        int split = hello.length / 2;

        handler.handleBinaryMessage(socket, new BinaryMessage(Arrays.copyOfRange(hello, 0, split), false));
        assertThat(state.isAuthenticated()).isFalse();
        handler.handleBinaryMessage(socket, new BinaryMessage(Arrays.copyOfRange(hello, split, hello.length), true));

        assertThat(state.isAuthenticated()).isTrue();
        assertThat(sentTo(socket)).extracting(RealtimeEnvelope::getPayloadCase)
            .containsExactly(RealtimeEnvelope.PayloadCase.SERVER_HELLO);
    }

    @Test
    void aTextFrameInPartsClosesOnceAsMalformed() throws Exception {
        WebSocketSession socket = socket("text");
        registry.register(socket);

        handler.handleTextMessage(socket, new TextMessage("a".repeat(properties.getMaxTextFrameBytes()), false));
        handler.handleTextMessage(socket, new TextMessage("b", true));

        assertThat(sentTo(socket)).hasSize(1);
        assertThat(closeStatus(socket).getCode()).isEqualTo(RealtimeCloseCode.REALTIME_CLOSE_CODE_MALFORMED_FRAME.getNumber());
    }

    private static BinaryMessage part(int size, boolean last) {
        return new BinaryMessage(new byte[size], last);
    }

    private byte[] hello() {
        return RealtimeEnvelope.newBuilder()
            .setProtocolVersion(properties.getProtocolVersion())
            .setClientHello(ClientHello.newBuilder()
                .setClientKind(ClientKind.CLIENT_KIND_MINECRAFT_PLUGIN)
                .setProtocolVersion(properties.getProtocolVersion())
                .setServerRole(ServerRole.SERVER_ROLE_MEMBER)
                .addSupportedTopics(Topic.TOPIC_NETWORK_MODERATION))
            .build()
            .toByteArray();
    }

    private static CloseStatus closeStatus(WebSocketSession socket) throws Exception {
        ArgumentCaptor<CloseStatus> closed = ArgumentCaptor.forClass(CloseStatus.class);
        verify(socket).close(closed.capture());
        return closed.getValue();
    }

    private static List<RealtimeEnvelope> sentTo(WebSocketSession socket) throws Exception {
        ArgumentCaptor<WebSocketMessage<?>> sent = ArgumentCaptor.captor();
        verify(socket, atLeast(0)).sendMessage(sent.capture());
        List<RealtimeEnvelope> envelopes = new ArrayList<>();
        for (WebSocketMessage<?> message : sent.getAllValues()) {
            if (message instanceof BinaryMessage binary) {
                envelopes.add(RealtimeEnvelope.parseFrom(binary.getPayload().duplicate()));
            }
        }
        return envelopes;
    }

    private static WebSocketSession socket(String id) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(id);
        when(socket.isOpen()).thenReturn(true);
        when(socket.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        return socket;
    }
}
