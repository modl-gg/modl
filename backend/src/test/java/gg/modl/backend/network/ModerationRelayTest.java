package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.protobuf.InvalidProtocolBufferException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.state.RealtimeOutbox;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class ModerationRelayTest {
    private static final long WAIT_SECONDS = 5;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-23T12:00:00Z"));
    private final NetworkSessionRegistry registry = new NetworkSessionRegistry();
    private final PausingOutbound outbound = new PausingOutbound();
    private final ModerationRelay relay = new ModerationRelay(registry, outbound, new ModerationStateCache(clock));

    @Test
    void aMemberWelcomedWhileASourceRetiresHearsTheRetirementLast() throws InterruptedException {
        NetworkSession core = connected(ServerRole.SERVER_ROLE_CORE, "proxy");
        relay.accept(core, ModerationStateEvent.newBuilder().setEpoch("e1").setRevision(1).build());
        registry.remove(core.connectionId());
        relay.coreClosed(core.connectionId());
        clock.advance(NetworkLimits.RETIRE_AFTER.plus(Duration.ofSeconds(1)));
        NetworkSession member = connected(ServerRole.SERVER_ROLE_MEMBER, "lobby");

        Thread welcome = daemon(() -> relay.memberWelcomed(member));
        welcome.start();
        assertThat(outbound.firstSendStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        Thread retirement = daemon(relay::retireDue);
        retirement.start();
        awaitBlockedOrDone(retirement);
        outbound.firstSendReleased.countDown();
        welcome.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        retirement.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        assertThat(outbound.delivered).extracting(ModerationStateEvent::getRetired).containsExactly(false, true);
    }

    private NetworkSession connected(ServerRole role, String name) {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        RealtimePrincipal principal = RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"),
            name + "-instance", MinecraftCredential.instanceKey(), role, name, "3.0.0");
        RealtimeConnectionState state = new RealtimeConnectionState(new RealtimeOutbox(100, 1 << 20), clock);
        state.authenticate(principal);
        state.subscribe(Topic.TOPIC_NETWORK_MODERATION);
        NetworkSession session = new NetworkSession(socket, state, principal, clock);
        registry.register(session);
        session.welcome();
        return session;
    }

    private static Thread daemon(Runnable task) {
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        return thread;
    }

    private static void awaitBlockedOrDone(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (thread.getState() != Thread.State.BLOCKED && thread.isAlive()) {
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.sleep(5);
        }
    }

    private static final class PausingOutbound extends NetworkOutbound {
        private final List<ModerationStateEvent> delivered = new CopyOnWriteArrayList<>();
        private final CountDownLatch firstSendStarted = new CountDownLatch(1);
        private final CountDownLatch firstSendReleased = new CountDownLatch(1);

        private PausingOutbound() {
            super(null, null);
        }

        @Override
        byte[] prepare(RealtimeEnvelope envelope) {
            return envelope.toByteArray();
        }

        @Override
        boolean sendLatest(NetworkSession target, String slot, byte[] payload) {
            if (firstSendStarted.getCount() > 0) {
                firstSendStarted.countDown();
                awaitRelease();
            }
            return delivered.add(moderationIn(payload));
        }

        private void awaitRelease() {
            try {
                assertThat(firstSendReleased.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException interrupted) {
                throw new IllegalStateException(interrupted);
            }
        }

        private static ModerationStateEvent moderationIn(byte[] payload) {
            try {
                return RealtimeEnvelope.parseFrom(payload).getModerationState();
            } catch (InvalidProtocolBufferException malformed) {
                throw new IllegalStateException(malformed);
            }
        }
    }
}
