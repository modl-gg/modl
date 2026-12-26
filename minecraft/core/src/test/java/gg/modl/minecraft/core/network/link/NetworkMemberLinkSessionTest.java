package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import org.java_websocket.WebSocket;
import org.java_websocket.framing.CloseFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NetworkMemberLinkSessionTest {
    private static final String CONFIG = "plugins/modl/connection.yml";
    private static final String HELD_SOURCE = "hub:proxy-1";

    private final List<String> events = new CopyOnWriteArrayList<>();
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final BlockingQueue<MemberActionOutcome> outcomes = new LinkedBlockingQueue<>();
    private final VoiceCaptureHandler voice = mock(VoiceCaptureHandler.class);
    private final NetworkMemberLink link = NetworkMemberLink.builder()
            .moderation(new RecordingModeration())
            .captures(new FakeReplayRequests(ReplayRecordingResult.of(ReplayRecordingOutcome.ERROR)))
            .voiceCaptures(voice)
            .statWipes((username, uuid, punishmentId) -> true)
            .featureSettings(new FeatureSettingsChannel(logger))
            .onlinePlayerCount(this::onlinePlayers)
            .serverName(() -> "lobby")
            .credentialsRejected(() -> events.add("key rejected"))
            .startupOutdated(() -> { })
            .configPath(CONFIG)
            .logger(logger)
            .build();
    private FakeMemberHub hub;
    private volatile boolean countFailsOnce;
    private volatile int onlinePlayers;

    @BeforeEach
    void startTheHub() throws InterruptedException {
        hub = FakeMemberHub.started(Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_NETWORK_VOICE);
    }

    @AfterEach
    void stopEverything() throws InterruptedException {
        link.shutdown();
        hub.stop(1000);
    }

    @Test
    void aRefusedProxyCommandAnswersAndNamesTheSetting() throws InterruptedException {
        WebSocket member = connect();

        link.send(MemberAction.proxyCommand("ban Steve"), outcomes::add);
        answer(member, MemberActionStatus.MEMBER_ACTION_STATUS_NOT_PERMITTED);

        assertEquals(MemberActionOutcome.NOT_PERMITTED, nextOutcome());
        assertEquals(Collections.singletonList(NetworkMemberLink.proxyCommandsDisabledNotice()), logger.warnings());
    }

    @Test
    void anotherRefusedActionAnswersWithoutTheProxyCommandNotice() throws InterruptedException {
        WebSocket member = connect();

        link.send(MemberAction.playerAction(MemberActionKind.TOGGLE_VANISH, UUID.randomUUID(), null), outcomes::add);
        answer(member, MemberActionStatus.MEMBER_ACTION_STATUS_NOT_PERMITTED);

        assertEquals(MemberActionOutcome.NOT_PERMITTED, nextOutcome());
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aDroppedSocketAnswersAWaitingAction() throws InterruptedException {
        WebSocket member = connect();
        link.send(MemberAction.playerAction(MemberActionKind.TOGGLE_VANISH, UUID.randomUUID(), null), outcomes::add);
        hub.nextFrame();

        member.closeConnection(CloseFrame.ABNORMAL_CLOSE, "dropped");

        assertEquals(MemberActionOutcome.NO_CORE, nextOutcome());
    }

    @Test
    void aProtocolViolationEndsTheLinkAndLiftsWhatTheNetworkHeld() throws InterruptedException {
        holdModerationState(connect()).close(RealtimeCloseCode.REALTIME_CLOSE_CODE_PROTOCOL_VIOLATION.getNumber(), "violation");

        String ended = NetworkMemberLink.endedNotice(TerminationReason.PROTOCOL_VIOLATION);
        eventually(() -> logger.warnings().contains(ended));
        assertEquals(Collections.singletonList(ended), logger.warnings());
        assertEquals(Arrays.asList("up", "accept " + HELD_SOURCE, "down", "retire " + HELD_SOURCE, "down"), events);
    }

    @Test
    void aRejectedKeyKeepsWhatTheNetworkHeld() throws InterruptedException {
        holdModerationState(connect()).close(RealtimeCloseCode.REALTIME_CLOSE_CODE_AUTHENTICATION_FAILED.getNumber(), "rejected");

        eventually(() -> events.contains("key rejected"));
        assertEquals(Collections.singletonList(NetworkMemberLink.rejectedKeyNotice(CONFIG)), logger.warnings());
        assertEquals(Arrays.asList("up", "accept " + HELD_SOURCE, "down", "key rejected"), events);
    }

    @Test
    void aSessionWithoutLiveUpdatesLiftsWhatTheNetworkHeld() throws InterruptedException {
        holdModerationState(connect());
        events.clear();

        link.connect(session(false));

        assertFalse(link.isConnected());
        assertEquals(Arrays.asList("down", "retire " + HELD_SOURCE, "down"), events);
    }

    @Test
    void aSessionThatConnectsDuringTheStopOpensNoConnection() throws InterruptedException {
        connect();
        link.shutdown();
        events.clear();

        link.connect(session(true));
        link.disconnect();

        assertFalse(hub.connectsWithin(500));
        assertTrue(events.isEmpty(), events.toString());
    }

    @Test
    void aBufferQueryThatFailsHereIsAnsweredAsUnknown() throws InterruptedException {
        when(voice.bufferState(any())).thenThrow(new IllegalStateException("no voice"));
        WebSocket member = connect();

        FakeMemberHub.send(member, RealtimeEnvelope.newBuilder().setVoiceBufferQuery(VoiceBufferQuery.newBuilder()
                .setRequestId("query-1").setTargetUuid(UUID.randomUUID().toString()).setExpectedServer("lobby")));

        VoiceBufferAnswer answer = hub.nextFrame().getVoiceBufferAnswer();
        assertEquals("query-1", answer.getRequestId());
        assertEquals(VoiceBufferState.UNKNOWN, VoiceBufferState.of(answer.getStatus()));
    }

    @Test
    void aPlayerCountThatFailsOnceIsReportedByTheNextFlush() throws InterruptedException {
        connect();
        assertEquals(0, hub.nextPlayerCount());

        countFailsOnce = true;
        onlinePlayers = 3;

        assertEquals(3, hub.nextPlayerCount());
        assertFalse(countFailsOnce);
    }

    private int onlinePlayers() {
        int count = onlinePlayers;
        if (countFailsOnce) {
            countFailsOnce = false;
            throw new IllegalStateException("the player list is not available");
        }
        return count;
    }

    private WebSocket connect() throws InterruptedException {
        link.connect(session(true));
        WebSocket member = hub.nextMember();
        eventually(() -> events.contains("up"));
        return member;
    }

    private WebSocket holdModerationState(WebSocket member) throws InterruptedException {
        FakeMemberHub.send(member, RealtimeEnvelope.newBuilder().setModerationState(ModerationStateEvent.newBuilder()
                .setSourceInstanceId("proxy-1").setEpoch("e").setRevision(1)));
        eventually(() -> events.contains("accept " + HELD_SOURCE));
        return member;
    }

    private void answer(WebSocket member, MemberActionStatus status) throws InterruptedException {
        FakeMemberHub.send(member, RealtimeEnvelope.newBuilder().setMemberActionResult(MemberActionResult.newBuilder()
                .setRequestId(hub.nextFrame().getMemberAction().getRequestId()).setStatus(status)));
    }

    private MemberActionOutcome nextOutcome() throws InterruptedException {
        return outcomes.poll(FakeMemberHub.WAIT_SECONDS, TimeUnit.SECONDS);
    }

    private MemberSession session(boolean liveUpdates) {
        return MemberSession.of(TestConnections.to(hub.origin(), "modl_key"),
                new StartupResponse("https://panel.example.test", null, "srv-member", liveUpdates, 1,
                        Arrays.asList(Topic.TOPIC_NETWORK_MODERATION.name(), Topic.TOPIC_NETWORK_VOICE.name()), true),
                new FakeModlHttpClient());
    }

    private static void eventually(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(FakeMemberHub.WAIT_SECONDS);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) TimeUnit.MILLISECONDS.sleep(10);
        assertTrue(condition.getAsBoolean());
    }

    private final class RecordingModeration implements ModerationSnapshotListener {
        @Override
        public void accept(String sourceId, ModerationSnapshot snapshot) {
            events.add("accept " + sourceId);
        }

        @Override
        public void retire(String sourceId) {
            events.add("retire " + sourceId);
        }

        @Override
        public void linkUp() {
            events.add("up");
        }

        @Override
        public void linkDown() {
            events.add("down");
        }
    }
}
