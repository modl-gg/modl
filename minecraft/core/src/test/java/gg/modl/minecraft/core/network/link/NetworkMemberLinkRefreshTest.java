package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerHello;
import gg.modl.proto.modl.v1.SyncRequestReason;
import gg.modl.proto.modl.v1.SyncRequestedEvent;
import gg.modl.proto.modl.v1.Topic;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkMemberLinkRefreshTest {
    private static final long WAIT_SECONDS = 20;

    private final Semaphore refreshes = new Semaphore(0);
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final Hub hub = new Hub();
    private final NetworkMemberLink link = NetworkMemberLink.builder()
            .moderation(new IgnoredModeration())
            .captures(new FakeReplayRequests(ReplayRecordingResult.of(ReplayRecordingOutcome.ERROR)))
            .statWipes((username, uuid, punishmentId) -> true)
            .featureSettings(new FeatureSettingsChannel(logger))
            .onlinePlayerCount(() -> 0)
            .serverName(() -> "lobby")
            .credentialsRejected(() -> { })
            .startupOutdated(refreshes::release)
            .configPath("plugins/modl/connection.yml")
            .logger(logger)
            .build();

    @BeforeEach
    void connectToTheHub() throws InterruptedException {
        hub.setReuseAddr(true);
        hub.start();
        assertTrue(hub.started.await(WAIT_SECONDS, TimeUnit.SECONDS));
        link.connect(MemberSession.of(TestConnections.to("http://127.0.0.1:" + hub.getPort(), "modl_key"),
                new StartupResponse("https://panel.example.test", null, "srv-member", true, 1,
                        Collections.singletonList(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS.name()), true),
                new FakeModlHttpClient()));
    }

    @AfterEach
    void stopEverything() throws InterruptedException {
        link.shutdown();
        hub.stop(1000);
    }

    @Test
    void aRequestedSyncReadsTheStartupAgain() throws InterruptedException {
        WebSocket member = hub.nextMember();
        assertEquals(0, refreshes.availablePermits());

        member.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1).setSyncRequested(SyncRequestedEvent.newBuilder()
                .setReason(SyncRequestReason.SYNC_REQUEST_REASON_PANEL_URL_CHANGED)).build().toByteArray());

        assertTrue(refreshes.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aReconnectReadsTheStartupAgain() throws InterruptedException {
        hub.nextMember().close();

        hub.nextMember();

        assertTrue(refreshes.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    private static final class Hub extends WebSocketServer {
        private final CountDownLatch started = new CountDownLatch(1);
        private final BlockingQueue<WebSocket> members = new LinkedBlockingQueue<>();

        private Hub() {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        }

        private WebSocket nextMember() throws InterruptedException {
            WebSocket member = members.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull(member, "the member never connected");
            return member;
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
            if (envelope.getPayloadCase() != PayloadCase.CLIENT_HELLO) return;
            socket.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                    .setServerHello(ServerHello.newBuilder().setProtocolVersion(1).setConnectionId("member")
                            .addAcceptedTopics(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS))
                    .build().toByteArray());
            members.add(socket);
        }

        @Override
        public void onError(WebSocket socket, Exception exception) {
        }

        @Override
        public void onStart() {
            started.countDown();
        }
    }

    private static final class IgnoredModeration implements ModerationSnapshotListener {
        @Override
        public void accept(String sourceId, ModerationSnapshot snapshot) {
        }

        @Override
        public void retire(String sourceId) {
        }

        @Override
        public void linkUp() {
        }

        @Override
        public void linkDown() {
        }
    }
}
