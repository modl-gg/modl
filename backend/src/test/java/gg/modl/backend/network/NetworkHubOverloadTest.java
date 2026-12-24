package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeOutboundExecutor;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.serverkey.service.ServerKeyCache;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class NetworkHubOverloadTest {
    private static final String TARGET = "1f8fad5b-d9cb-469f-a165-70867728950e";
    private static final long WAIT_SECONDS = 5;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final RealtimeProperties properties = new RealtimeProperties();
    private final RealtimeConnectionRegistry connections = new RealtimeConnectionRegistry(properties, clock);
    private final RealtimeMetrics metrics = new RealtimeMetrics(new SimpleMeterRegistry());
    private final AtomicBoolean rejecting = new AtomicBoolean();
    private final CountDownLatch closingInline = new CountDownLatch(1);
    private final CountDownLatch registryHeld = new CountDownLatch(1);
    private final AtomicBoolean pauseNextClose = new AtomicBoolean();
    private final PausingRegistry registry = new PausingRegistry();
    private final ServerKeyCache serverKeys = mock(ServerKeyCache.class);
    private final NetworkHub hub;

    NetworkHubOverloadTest() {
        Executor workers = task -> {
            if (rejecting.get()) {
                throw new RejectedExecutionException("outbound queue is full");
            }
            task.run();
        };
        RealtimeConnectionCleanup cleanup = new RealtimeConnectionCleanup(connections,
            new RealtimeMessageRateLimiter(properties, clock), new PluginInboundBudget(clock), metrics, this::closed);
        RealtimeSessionOperations operations = new RealtimeSessionOperations(connections, cleanup, metrics,
            new RealtimeOutboundExecutor(workers));
        NetworkOutbound outbound = new NetworkOutbound(new RealtimeCodec(properties, clock), operations);
        HostedPlayerIndex hostedPlayers = new HostedPlayerIndex();
        NetworkVoiceRoster voiceRoster = new NetworkVoiceRoster(registry, outbound, clock);
        hub = new NetworkHub(registry, outbound, new ModerationStateCache(clock), hostedPlayers,
            new PendingMemberActions(clock), new CaptureRequests(clock), new StatWipeDeliveries(clock), serverKeys,
            FeatureSettingsEvent::getDefaultInstance, voiceRoster,
            new NetworkWatchLists(registry, outbound, voiceRoster, hostedPlayers), clock);
    }

    @Test
    void aRosterSendThatClosesAMemberInlineNeverBlocksAPlacementUpdate() throws InterruptedException, IOException {
        RealtimeConnectionState core = join(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "proxy-instance",
            "Proxy");
        when(serverKeys.findById("lobby-key")).thenReturn(Optional.of(new ServerKey("lobby-key", "lobby",
            ServerKeyScope.BEHIND_PROXY, false, "l".repeat(64), "abcdefgh", null, Instant.EPOCH, null)));
        RealtimeConnectionState lobby = join(ServerRole.SERVER_ROLE_MEMBER,
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "lobby-instance", "lobby");
        hub.accept(core, placements());
        hub.accept(core, RealtimeEnvelope.newBuilder().setVoiceMuteRoster(VoiceMuteRosterEvent.newBuilder()
            .setEpoch("e1").setRevision(1).setPage(0).setPageCount(1)
            .addEntries(VoiceMuteEntry.newBuilder().setMinecraftUuid(TARGET))).build());

        rejecting.set(true);
        pauseNextClose.set(true);
        Thread publisher = daemon(hub::publishVoiceRosters);
        publisher.start();
        assertThat(closingInline.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        registry.pauseNextLock(registryHeld);
        Thread placements = daemon(() -> hub.accept(core, placements()));
        placements.start();

        publisher.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        placements.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        assertThat(registryHeld.getCount()).isZero();
        assertThat(publisher.isAlive()).isFalse();
        assertThat(placements.isAlive()).isFalse();
        assertThat(registry.get(lobby.getConnectionId())).isEmpty();
    }

    private void closed(Object event) {
        if (!(event instanceof RealtimeConnectionClosedEvent closed)) {
            return;
        }
        if (pauseNextClose.getAndSet(false)) {
            closingInline.countDown();
            awaitQuietly(registryHeld);
        }
        hub.onClosed(closed);
    }

    private RealtimeConnectionState join(ServerRole role, MinecraftCredential credential, String instanceId, String name)
        throws IOException {
        WebSocketSession socket = socket();
        RealtimeConnectionState state = connections.register(socket);
        RealtimePrincipal principal = RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"),
            instanceId, credential, role, name, "3.0.0");
        assertThat(hub.admit(socket, state, principal)).isEqualTo(NetworkHub.Admission.ADMITTED);
        state.authenticate(principal);
        state.subscribe(Topic.TOPIC_NETWORK_VOICE);
        hub.welcome(state);
        return state;
    }

    private static WebSocketSession socket() throws IOException {
        AtomicBoolean open = new AtomicBoolean(true);
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn(UUID.randomUUID().toString());
        when(socket.getAttributes()).thenReturn(new ConcurrentHashMap<>());
        when(socket.isOpen()).thenAnswer(invocation -> open.get());
        doAnswer(invocation -> {
            open.set(false);
            return null;
        }).when(socket).close(any(CloseStatus.class));
        return socket;
    }

    private static RealtimeEnvelope placements() {
        return RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setReplace(true).setSnapshotComplete(true).setOnlineCount(1)
            .addPlacements(PlayerPlacement.newBuilder().setMinecraftUuid(TARGET).setServerName("lobby"))).build();
    }

    private static Thread daemon(Runnable work) {
        Thread thread = new Thread(work);
        thread.setDaemon(true);
        return thread;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class PausingRegistry extends NetworkSessionRegistry {
        private volatile Optional<CountDownLatch> signalOnNextLock = Optional.empty();

        void pauseNextLock(CountDownLatch signal) {
            signalOnNextLock = Optional.of(signal);
        }

        @Override
        synchronized <T> Optional<T> whileRegistered(String connectionId, Supplier<T> action) {
            Optional<CountDownLatch> signal = signalOnNextLock;
            signalOnNextLock = Optional.empty();
            signal.ifPresent(CountDownLatch::countDown);
            return super.whileRegistered(connectionId, action);
        }
    }
}
