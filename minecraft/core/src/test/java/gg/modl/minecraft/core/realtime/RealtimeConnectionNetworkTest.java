package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.core.boot.VersionMismatchFailure;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerHello;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.SyncRequestedEvent;
import gg.modl.proto.modl.v1.Topic;
import org.java_websocket.WebSocket;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealtimeConnectionNetworkTest {
    private static final long TEST_HANDSHAKE_TIMEOUT_MILLIS = 300;
    private static final long INITIAL_RECONNECT_DELAY_MILLIS = 50;
    private static final long WAIT_SECONDS = 20;
    private static final long ANSWERED_HANDSHAKE_TIMEOUT_MILLIS = 1_000;
    private static final int STOP_ATTEMPTS = 20;
    private static final long SLOW_LISTENER_MILLIS = 200;
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(5);
    private static final long PAST_THE_DEADLINE_MILLIS = ANSWERED_HANDSHAKE_TIMEOUT_MILLIS * 3 / 2;

    @Test
    void rateLimitAndVersionMismatchClosesReconnectInsteadOfStopping() {
        int rateLimited = RealtimeCloseCode.REALTIME_CLOSE_CODE_RATE_LIMITED.getNumber();
        int mismatch = RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH.getNumber();

        assertTrue(RealtimeConnection.isRateLimitedClose(rateLimited));
        assertTrue(RealtimeConnection.isVersionMismatchClose(mismatch));
        assertFalse(RealtimeConnection.terminationForClose(rateLimited).isPresent());
        assertFalse(RealtimeConnection.terminationForClose(mismatch).isPresent());
        assertTrue(RealtimeConnection.RATE_LIMITED_RECONNECT_DELAY_MS <= 60_000);
    }

    @Test
    void aVersionMismatchCloseNamesTheServerVersion() {
        RealtimeConnection connection = new RealtimeConnection(TestConnections.to("http://127.0.0.1:1", "key"), 1,
                Collections.singleton(Topic.TOPIC_NETWORK_MODERATION), () -> "lobby", null, ServerRole.SERVER_ROLE_MEMBER,
                new RecordingPluginLogger(), false);

        VersionMismatchFailure failure = connection.versionMismatch("9.0.1");

        assertEquals("9.0.1", failure.serverVersion());
        assertEquals("", connection.versionMismatch("Version mismatch: modl server 9.0.1").serverVersion());
        assertEquals("", connection.versionMismatch("").serverVersion());
    }

    @Test
    void aBackendThatNeverAnswersTheUpgradeIsAbandonedAndRetried() throws Exception {
        try (SilentBackend backend = new SilentBackend(2)) {
            RecordingPluginLogger logger = new RecordingPluginLogger();
            RealtimeConnection connection = connectionTo(backend.port(), logger, TEST_HANDSHAKE_TIMEOUT_MILLIS);
            try {
                connection.start();

                assertTrue(backend.accepted.await(WAIT_SECONDS, TimeUnit.SECONDS), "the plugin never retried the silent backend");
                assertFalse(connection.isConnected());
                assertTrue(logger.warnings().stream().anyMatch(warning -> warning.contains("No answer from the backend")));
            } finally {
                connection.stop();
            }
        }
    }

    @Test
    void aBackendThatRefusesTheConnectionIsRetriedWithoutConsoleWarnings() throws Exception {
        try (Socket boundWithoutListening = new Socket()) {
            boundWithoutListening.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            assertRefusedConnectionsAreRetriedQuietly(boundWithoutListening.getLocalPort());
        }
    }

    private static void assertRefusedConnectionsAreRetriedQuietly(int refusedPort) throws InterruptedException {
        RecordingPluginLogger logger = new RecordingPluginLogger();
        RealtimeConnection connection = new RealtimeConnection(TestConnections.to("http://127.0.0.1:" + refusedPort, "key"), 1,
                Collections.singleton(Topic.TOPIC_NETWORK_MODERATION), () -> "lobby", null, ServerRole.SERVER_ROLE_MEMBER,
                logger, false,
                new RealtimeTimings(RealtimeTimings.STANDARD.getHandshakeTimeoutMillis(), INITIAL_RECONNECT_DELAY_MILLIS));
        CountingListener listener = new CountingListener();
        connection.addListener(listener);
        try {
            connection.start();

            long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(WAIT_SECONDS);
            while (listener.disconnects.get() < 2 && System.currentTimeMillis() < deadline) {
                TimeUnit.MILLISECONDS.sleep(50);
            }

            assertTrue(listener.disconnects.get() >= 2, "the plugin never retried the refused connection");
            assertTrue(logger.debugs().stream().anyMatch(line -> line.startsWith("[Realtime] WebSocket error: ")));
            assertEquals(Collections.emptyList(), logger.warnings());
        } finally {
            connection.stop();
        }
    }

    @Test
    void theHandshakeDeadlineEndsOnceTheServerHelloArrives() throws Exception {
        HelloBackend backend = startedBackend();
        RealtimeConnection connection = null;
        try {
            connection = connectionTo(backend.getPort(), new RecordingPluginLogger(), ANSWERED_HANDSHAKE_TIMEOUT_MILLIS);
            CountingListener listener = new CountingListener();
            connection.addListener(listener);
            connection.start();

            assertTrue(listener.connected.await(WAIT_SECONDS, TimeUnit.SECONDS), "the plugin never connected");
            TimeUnit.MILLISECONDS.sleep(PAST_THE_DEADLINE_MILLIS);

            assertTrue(connection.isConnected());
            assertEquals(0, listener.disconnects.get());
            assertEquals(1, backend.hellos.get());
        } finally {
            if (connection != null) connection.stop();
            backend.stop(1000);
        }
    }

    @Test
    void stoppingWhileTheBackendClosesReturns() throws Exception {
        HelloBackend backend = startedBackend();
        try {
            for (int attempt = 0; attempt < STOP_ATTEMPTS; attempt++) {
                RealtimeConnection connection = connectionTo(backend.getPort(), new RecordingPluginLogger(),
                        ANSWERED_HANDSHAKE_TIMEOUT_MILLIS);
                CountingListener listener = new CountingListener();
                connection.addListener(listener);
                connection.start();
                assertTrue(listener.connected.await(WAIT_SECONDS, TimeUnit.SECONDS), "the plugin never connected");

                backend.closeEverySession();
                assertTimeoutPreemptively(STOP_TIMEOUT, connection::stop);
            }
        } finally {
            backend.stop(1000);
        }
    }

    @Test
    void aListenerThatWaitsForTheStoppingThreadNeverHoldsUpTheStop() throws Exception {
        HelloBackend backend = startedBackend();
        try {
            Object lifecycle = new Object();
            CountDownLatch notified = new CountDownLatch(1);
            RealtimeConnection connection = connectionTo(backend.getPort(), new RecordingPluginLogger(),
                    ANSWERED_HANDSHAKE_TIMEOUT_MILLIS);
            CountingListener listener = new CountingListener() {
                @Override
                public void onDisconnected() {
                    notified.countDown();
                    synchronized (lifecycle) {
                        super.onDisconnected();
                    }
                }
            };
            connection.addListener(listener);
            connection.start();
            assertTrue(listener.connected.await(WAIT_SECONDS, TimeUnit.SECONDS), "the plugin never connected");

            assertTimeoutPreemptively(STOP_TIMEOUT, () -> {
                synchronized (lifecycle) {
                    backend.closeEverySession();
                    assertTrue(notified.await(WAIT_SECONDS, TimeUnit.SECONDS), "the close was never reported");
                    connection.stop();
                }
            });
        } finally {
            backend.stop(1000);
        }
    }

    @Test
    void aSessionClosedRightAfterItsHelloIsReportedInThatOrder() throws Exception {
        HelloBackend backend = startedBackend();
        backend.closeAfterHello = true;
        List<String> events = new CopyOnWriteArrayList<>();
        CountDownLatch ended = new CountDownLatch(1);
        RealtimeConnection connection = connectionTo(backend.getPort(), new RecordingPluginLogger(),
                ANSWERED_HANDSHAKE_TIMEOUT_MILLIS);
        connection.addListener(new CountingListener() {
            @Override
            public void onConnected(boolean first) {
                if (!first) return;
                events.add("connecting");
                try {
                    TimeUnit.MILLISECONDS.sleep(SLOW_LISTENER_MILLIS);
                } catch (InterruptedException interrupted) {
                    events.add("interrupted");
                }
                events.add("connected");
            }

            @Override
            public void onDisconnected() {
                if (ended.getCount() == 0) return;
                events.add("disconnected");
                ended.countDown();
            }
        });
        try {
            connection.start();

            assertTrue(ended.await(WAIT_SECONDS, TimeUnit.SECONDS), "the close was never reported");
            assertEquals(Arrays.asList("connecting", "connected", "disconnected"), events);
        } finally {
            connection.stop();
            backend.stop(1000);
        }
    }

    @Test
    void anEventIsNotAnswered() throws Exception {
        HelloBackend backend = startedBackend();
        RealtimeConnection connection = connectionTo(backend.getPort(), new RecordingPluginLogger(),
                ANSWERED_HANDSHAKE_TIMEOUT_MILLIS);
        CountDownLatch pushes = new CountDownLatch(2);
        connection.register(RealtimeEnvelope.PayloadCase.SYNC_REQUESTED, envelope -> {
            pushes.countDown();
            connection.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                    .setHeartbeat(Heartbeat.newBuilder().setSequence(pushes.getCount())).build());
        });
        try {
            connection.start();
            assertTrue(backend.subscribed.await(WAIT_SECONDS, TimeUnit.SECONDS), "the plugin never subscribed");

            backend.broadcast(syncRequest("event-1"));
            backend.broadcast(syncRequest("event-2"));

            assertTrue(pushes.await(WAIT_SECONDS, TimeUnit.SECONDS), "the events never arrived");
            assertTrue(backend.heartbeats.await(WAIT_SECONDS, TimeUnit.SECONDS));
            assertEquals(Arrays.asList(RealtimeEnvelope.PayloadCase.CLIENT_HELLO, RealtimeEnvelope.PayloadCase.SUBSCRIBE,
                    RealtimeEnvelope.PayloadCase.HEARTBEAT, RealtimeEnvelope.PayloadCase.HEARTBEAT), backend.received);
        } finally {
            connection.stop();
            backend.stop(1000);
        }
    }

    private static byte[] syncRequest(String eventId) {
        return RealtimeEnvelope.newBuilder().setProtocolVersion(1).setEventId(eventId)
                .setSyncRequested(SyncRequestedEvent.getDefaultInstance()).build().toByteArray();
    }

    private static HelloBackend startedBackend() throws InterruptedException {
        HelloBackend backend = new HelloBackend();
        backend.setReuseAddr(true);
        backend.start();
        assertTrue(backend.started.await(WAIT_SECONDS, TimeUnit.SECONDS));
        return backend;
    }

    private static RealtimeConnection connectionTo(int port, RecordingPluginLogger logger, long handshakeTimeoutMillis) {
        return new RealtimeConnection(TestConnections.to("http://127.0.0.1:" + port, "key"), 1,
                Collections.singleton(Topic.TOPIC_MINECRAFT_PUNISHMENTS), () -> "Server 1", null,
                ServerRole.SERVER_ROLE_CORE, logger, false,
                new RealtimeTimings(handshakeTimeoutMillis, INITIAL_RECONNECT_DELAY_MILLIS));
    }

    private static final class SilentBackend implements AutoCloseable {
        private final ServerSocket server;
        private final CountDownLatch accepted;
        private final List<Socket> sockets = new CopyOnWriteArrayList<>();

        private SilentBackend(int expectedConnections) throws IOException {
            this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            this.accepted = new CountDownLatch(expectedConnections);
            Thread acceptor = new Thread(this::acceptForever, "silent-backend");
            acceptor.setDaemon(true);
            acceptor.start();
        }

        private int port() {
            return server.getLocalPort();
        }

        private void acceptForever() {
            while (!server.isClosed()) {
                try {
                    sockets.add(server.accept());
                    accepted.countDown();
                } catch (IOException closed) {
                    return;
                }
            }
        }

        @Override
        public void close() throws IOException {
            server.close();
            for (Socket socket : sockets) {
                socket.close();
            }
        }
    }

    private static final class HelloBackend extends WebSocketServer {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch subscribed = new CountDownLatch(1);
        private final CountDownLatch heartbeats = new CountDownLatch(2);
        private final AtomicInteger hellos = new AtomicInteger();
        private final List<RealtimeEnvelope.PayloadCase> received = new CopyOnWriteArrayList<>();
        private volatile boolean closeAfterHello;

        private void closeEverySession() {
            for (WebSocket socket : getConnections()) socket.close(CloseFrame.NORMAL);
        }

        private HelloBackend() {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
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
            received.add(envelope.getPayloadCase());
            if (envelope.getPayloadCase() == RealtimeEnvelope.PayloadCase.SUBSCRIBE) subscribed.countDown();
            if (envelope.getPayloadCase() == RealtimeEnvelope.PayloadCase.HEARTBEAT) heartbeats.countDown();
            if (envelope.getPayloadCase() != RealtimeEnvelope.PayloadCase.CLIENT_HELLO) return;
            int hello = hellos.incrementAndGet();
            socket.send(RealtimeEnvelope.newBuilder().setProtocolVersion(1)
                    .setServerHello(ServerHello.newBuilder().setProtocolVersion(1).setConnectionId("c" + hello))
                    .build().toByteArray());
            if (closeAfterHello) socket.close(CloseFrame.NORMAL);
        }

        @Override
        public void onError(WebSocket socket, Exception exception) {
        }

        @Override
        public void onStart() {
            started.countDown();
        }
    }

    private static class CountingListener implements ConnectionListener {
        private final CountDownLatch connected = new CountDownLatch(1);
        private final AtomicInteger disconnects = new AtomicInteger();

        @Override
        public void onConnected(boolean first) {
            connected.countDown();
        }

        @Override
        public void onDisconnected() {
            disconnects.incrementAndGet();
        }

        @Override
        public void onReplaced() {
        }

        @Override
        public void onTerminated(TerminationReason reason) {
        }
    }
}
