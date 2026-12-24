package gg.modl.minecraft.core;

import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.boot.TestBackendSessions;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.voice.ProxyVoice;
import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePluginType;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.ServerHello;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSettings;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class BackendServicesFeatureSettingsTest {
    private static final long WAIT_SECONDS = 20;
    private static final String PANEL_URL = "https://panel.example.test";
    private static final UUID SPEAKER = UUID.fromString("8f0c4c9e-5b6a-4a51-9a3f-1d2e3c4b5a69");

    @TempDir
    Path dataDirectory;

    private final HubBackend hub = new HubBackend();
    private final FakePlatform proxy = new FakePlatform();
    private final FakePlasmoVoice plasmo = new FakePlasmoVoice();
    private @Nullable PluginLoader loader;
    private @Nullable BackendServices backend;

    @BeforeEach
    void startTheHub() throws InterruptedException {
        hub.setReuseAddr(true);
        hub.start();
        assertTrue(hub.started.await(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @AfterEach
    void stopEverything() throws InterruptedException {
        BackendServices running = backend;
        if (running != null) running.shutdown();
        PluginLoader prepared = loader;
        if (prepared != null) prepared.shutdown();
        hub.stop(1000);
    }

    @Test
    void aProxySubscribesToTheFeatureSettingsAndReportsItsVoiceStatus() throws InterruptedException {
        connectTheProxy();

        RealtimeEnvelope hello = hub.next(PayloadCase.CLIENT_HELLO);
        assertTrue(hello.getClientHello().getSupportedTopicsList().contains(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS));
        ServerFeatureStatus status = hub.next(PayloadCase.FEATURE_STATUS).getFeatureStatus();
        assertTrue(status.getServerFeaturesAbsent());
        assertTrue(status.getVoice().getVoiceMutesActive());
        assertEquals(VoicePluginKind.VOICE_PLUGIN_KIND_PLASMO_VOICE,
                status.getVoice().getDetectedVoicePlugins(0).getKind());
    }

    @Test
    void theStatusIsSentAgainWhenTheHubLostMessages() throws InterruptedException {
        connectTheProxy();
        ServerFeatureStatus reported = hub.next(PayloadCase.FEATURE_STATUS).getFeatureStatus();

        hub.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                .setNetworkResend(NetworkResendRequest.newBuilder().setHostedPlayers(true))
                .build());

        assertEquals(reported, hub.next(PayloadCase.FEATURE_STATUS).getFeatureStatus());
    }

    @Test
    void aProxyLeavesTheProcessingNoticeToTheServersThatRecordVoice() throws InterruptedException {
        connectTheProxy();
        hub.next(PayloadCase.FEATURE_STATUS);
        VoiceHost host = plasmo.attachedHost();
        host.sessions().connected(SPEAKER);

        hub.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                .setFeatureSettings(FeatureSettingsEvent.newBuilder()
                        .setVoice(VoiceSettings.newBuilder().setVersion(1).setProcessingActive(true)))
                .build());

        requestCapture();
        hub.next(PayloadCase.VOICE_CAPTURE_RESULT);
        assertTrue(proxy.sentTexts().isEmpty(), "the proxy told a player about voice it never records");
    }

    @Test
    void aStandaloneCoreReportsItsPlayersAndAnswersThePanelsVoiceCaptures() throws InterruptedException {
        connectTheProxy();
        List<VoiceCaptureRequest> captured = new CopyOnWriteArrayList<>();
        BackendServices services = backend;
        assertNotNull(services);
        services.answerVoiceCapturesWith(new FakeCaptures(captured));

        assertTrue(hub.next(PayloadCase.HOSTED_PLAYERS).getHostedPlayers().getSnapshotComplete());
        requestCapture();

        VoiceCaptureResult result = hub.next(PayloadCase.VOICE_CAPTURE_RESULT).getVoiceCaptureResult();
        assertEquals("request-1", result.getRequestId());
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED, result.getOutcome());
        assertEquals(SPEAKER.toString(), captured.get(0).getTargetUuid());
    }

    @Test
    void aStandaloneCoreRefusesThePanelsVoiceCapturesWhileNothingAnswersThem() throws InterruptedException {
        connectTheProxy();
        hub.next(PayloadCase.HOSTED_PLAYERS);

        requestCapture();

        VoiceCaptureResult result = hub.next(PayloadCase.VOICE_CAPTURE_RESULT).getVoiceCaptureResult();
        assertEquals("request-1", result.getRequestId());
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_DISABLED, result.getOutcome());
    }

    private void requestCapture() {
        hub.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                .setVoiceCaptureRequest(VoiceCaptureRequest.newBuilder().setRequestId("request-1").setTargetUuid(SPEAKER.toString()))
                .build());
    }

    private void connectTheProxy() {
        PluginLoader prepared = PluginLoader.create(proxy, dataDirectory, new ChatMessageCache(),
                () -> CoreState.RUNNING, new LoadedDriverLibraries(), false, false);
        loader = prepared;
        BackendServices services = BackendServices.create(prepared, TestBackendSessions.withNetworkRealtime(
                BackendEndpoint.of("http://127.0.0.1:" + hub.getPort(), "modl_key"), PANEL_URL,
                Arrays.asList(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS.name(), Topic.TOPIC_NETWORK_VOICE.name())));
        backend = services;
        ProxyVoice.create(plasmo, prepared.getVoiceMuteRoster(), proxy, prepared::getLocaleManager,
                Optional::<String>empty, prepared.getLogger()).install(services);
        services.start();
    }

    private static final class FakeCaptures implements VoiceCaptureHandler {
        private final List<VoiceCaptureRequest> captured;

        private FakeCaptures(List<VoiceCaptureRequest> captured) {
            this.captured = captured;
        }

        @Override
        public CompletableFuture<VoiceCaptureResult> capture(VoiceCaptureRequest request) {
            captured.add(request);
            return CompletableFuture.completedFuture(VoiceCaptureResult.newBuilder().setRequestId(request.getRequestId())
                    .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED).build());
        }

        @Override
        public boolean offers(VoiceOfferQuery query) {
            return false;
        }

        @Override
        public VoiceBufferState bufferState(VoiceBufferQuery query) {
            return VoiceBufferState.OFF;
        }

        @Override
        public void raiseBuffering(VoiceBufferRankRequest request) {
        }
    }

    private static final class FakePlasmoVoice implements VoiceIntegration {
        private final AtomicReference<@Nullable VoiceHost> host = new AtomicReference<>();

        @Override
        public VoicePluginType type() {
            return VoicePluginType.PLASMO_VOICE;
        }

        @Override
        public String installedVersion() {
            return "2.1.4";
        }

        @Override
        public VoiceAttachment attach(VoiceHost attachedTo) {
            host.set(attachedTo);
            return new VoiceAttachment() {
                @Override
                public Set<VoiceCapability> capabilities() {
                    return EnumSet.of(VoiceCapability.MUTE);
                }

                @Override
                public void detach() {
                }
            };
        }

        private VoiceHost attachedHost() {
            VoiceHost attached = host.get();
            assertNotNull(attached, "the voice integration was never attached");
            return attached;
        }
    }

    private static final class HubBackend extends WebSocketServer {
        private final CountDownLatch started = new CountDownLatch(1);
        private final BlockingQueue<RealtimeEnvelope> received = new LinkedBlockingQueue<>();
        private final AtomicReference<@Nullable WebSocket> core = new AtomicReference<>();

        private HubBackend() {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        }

        private RealtimeEnvelope next(PayloadCase wanted) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            while (true) {
                long left = deadline - System.nanoTime();
                RealtimeEnvelope envelope = left > 0 ? received.poll(left, TimeUnit.NANOSECONDS) : null;
                if (envelope == null) return fail("the proxy never sent " + wanted);
                if (envelope.getPayloadCase() == wanted) return envelope;
            }
        }

        private void send(RealtimeEnvelope envelope) {
            WebSocket socket = core.get();
            assertNotNull(socket, "the proxy is not connected");
            socket.send(envelope.toByteArray());
        }

        @Override
        public void onOpen(WebSocket socket, ClientHandshake handshake) {
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
        }

        @Override
        public void onMessage(WebSocket socket, String message) {
        }

        @Override
        public void onMessage(WebSocket socket, ByteBuffer message) {
            RealtimeEnvelope envelope;
            try {
                envelope = RealtimeEnvelope.parseFrom(message);
            } catch (Exception malformed) {
                return;
            }
            received.add(envelope);
            if (envelope.getPayloadCase() != PayloadCase.CLIENT_HELLO) return;
            core.set(socket);
            socket.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                    .setServerHello(ServerHello.newBuilder().setProtocolVersion(1).setConnectionId("proxy")
                            .addAcceptedTopics(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS)
                            .addAcceptedTopics(Topic.TOPIC_NETWORK_VOICE))
                    .build().toByteArray());
        }

        @Override
        public void onError(WebSocket socket, Exception exception) {
        }

        @Override
        public void onStart() {
            started.countDown();
        }
    }
}
