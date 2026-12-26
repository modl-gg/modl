package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestConnections;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.SyncRequestReason;
import gg.modl.proto.modl.v1.SyncRequestedEvent;
import gg.modl.proto.modl.v1.Topic;
import org.java_websocket.WebSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class NetworkMemberLinkRefreshTest {
    private final Semaphore refreshes = new Semaphore(0);
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final NetworkMemberLink link = NetworkMemberLink.builder()
            .moderation(mock(ModerationSnapshotListener.class))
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
    private FakeMemberHub hub;

    @BeforeEach
    void connectToTheHub() throws InterruptedException {
        hub = FakeMemberHub.started(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        link.connect(MemberSession.of(TestConnections.to(hub.origin(), "modl_key"),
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

        FakeMemberHub.send(member, RealtimeEnvelope.newBuilder().setSyncRequested(SyncRequestedEvent.newBuilder()
                .setReason(SyncRequestReason.SYNC_REQUEST_REASON_PANEL_URL_CHANGED)));

        assertTrue(refreshes.tryAcquire(FakeMemberHub.WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aReconnectReadsTheStartupAgain() throws InterruptedException {
        hub.nextMember().close();

        hub.nextMember();

        assertTrue(refreshes.tryAcquire(FakeMemberHub.WAIT_SECONDS, TimeUnit.SECONDS));
    }
}
