package gg.modl.minecraft.core.feature;

import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.replay.settings.ReplayNumberSetting;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.minecraft.core.voice.VoiceStatus;
import gg.modl.proto.modl.v1.ReplaySettings;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.VoiceSettings;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FeatureSettingsChannelTest {
    private static final PluginLogger LOGGER = new PluginLogger() {
        @Override public void info(String message) {}
        @Override public void warning(String message) {}
        @Override public void severe(String message) {}
    };

    @Test
    void settingsReceivedBeforeTheFeaturesStartAreAppliedWhenTheyBind() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        RecordingTarget target = new RecordingTarget();

        channel.receive(envelope(ReplaySettings.newBuilder().setEnabled(true).setRecordEveryPlayer(true)
                .setWindowSeconds(90).setRadiusBlocks(48).setMemoryBudgetMb(128).setAnticheatName("Grim").build()));
        channel.bind(target);
        channel.receive(envelope(ReplaySettings.getDefaultInstance()));
        channel.unbind();
        channel.receive(envelope(ReplaySettings.newBuilder().setEnabled(true).build()));

        assertEquals(2, target.applied.size());
        FeatureSettings first = target.applied.get(0);
        assertTrue(first.recordsEveryPlayer());
        assertFalse(first.startsRecordingAtFlags());
        assertEquals(90, first.getWindowSeconds());
        assertEquals("Grim", first.getAnticheatName());
        assertFalse(target.applied.get(1).isReplaysEnabled());
    }

    @Test
    void anOlderVersionArrivingLateIsIgnored() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        RecordingTarget target = new RecordingTarget();
        channel.bind(target);

        channel.receive(versioned(5, ReplaySettings.newBuilder().setEnabled(false).build()));
        channel.receive(versioned(4, ReplaySettings.newBuilder().setEnabled(true).build()));

        assertEquals(1, target.applied.size());
        assertFalse(target.applied.get(0).isReplaysEnabled());
    }

    @Test
    void missingValuesReadAsTheDefaults() {
        FeatureSettings settings = FeatureSettings.fromProto(ReplaySettings.getDefaultInstance());

        assertEquals(ReplayNumberSetting.WINDOW_SECONDS.defaultValue(), settings.getWindowSeconds());
        assertEquals(ReplayNumberSetting.RADIUS_BLOCKS.defaultValue(), settings.getRadiusBlocks());
        assertEquals(ReplayNumberSetting.MEMORY_BUDGET_MB.defaultValue(), settings.getMemoryBudgetMb());
    }

    @Test
    void valuesOutsideTheirRangesAreBoundedOnTheServer() {
        FeatureSettings settings = FeatureSettings.fromProto(ReplaySettings.newBuilder().setEnabled(true)
                .setAnticheatIntegration(true).setRecordOnAnticheatFlag(true)
                .setWindowSeconds(5).setRadiusBlocks(-1).setMemoryBudgetMb(4096).setAnticheatName("  ").build());

        assertEquals(ReplayNumberSetting.WINDOW_SECONDS.min(), settings.getWindowSeconds());
        assertEquals(ReplayNumberSetting.RADIUS_BLOCKS.defaultValue(), settings.getRadiusBlocks());
        assertEquals(ReplayNumberSetting.MEMORY_BUDGET_MB.max(), settings.getMemoryBudgetMb());
        assertEquals(FeatureSettings.NONE.getAnticheatName(), settings.getAnticheatName());
        assertTrue(settings.startsRecordingAtFlags());
        assertEquals(1024L * 1024L * 1024L, settings.memoryBudgetBytes());
    }

    @Test
    void negativeValuesReadAsTheDefaults() {
        FeatureSettings settings = FeatureSettings.fromProto(ReplaySettings.newBuilder().setWindowSeconds(-30)
                .setRadiusBlocks(-1).setMemoryBudgetMb(-512).build());

        assertEquals(ReplayNumberSetting.WINDOW_SECONDS.defaultValue(), settings.getWindowSeconds());
        assertEquals(ReplayNumberSetting.RADIUS_BLOCKS.defaultValue(), settings.getRadiusBlocks());
        assertEquals(ReplayNumberSetting.MEMORY_BUDGET_MB.defaultValue(), settings.getMemoryBudgetMb());
    }

    @Test
    void theMemoryBudgetIsTheConfiguredRequestLeftForTheEvidenceBudgetToClamp() {
        FeatureSettings settings = FeatureSettings.fromProto(ReplaySettings.newBuilder().setMemoryBudgetMb(512).build());

        assertEquals(512L * 1024L * 1024L, settings.memoryBudgetBytes());
    }

    @Test
    void replaysAreEnabledOnlyOnceTheSettingsSaySo() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        assertFalse(channel.replaysEnabled());

        channel.receive(versioned(1, ReplaySettings.newBuilder().setEnabled(true).build()));
        assertTrue(channel.replaysEnabled());

        channel.receive(versioned(2, ReplaySettings.getDefaultInstance()));
        assertFalse(channel.replaysEnabled());
    }

    @Test
    void aNewerReplaySettingWaitsUntilTheFeaturesHaveAppliedTheOlderOne() throws Exception {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        Gate olderSetting = new Gate();
        List<Boolean> appliedReplays = new CopyOnWriteArrayList<>();
        channel.bind(new RecordingTarget() {
            @Override
            public void applyFeatureSettings(FeatureSettings settings) {
                if (settings.isReplaysEnabled()) olderSetting.pass();
                appliedReplays.add(settings.isReplaysEnabled());
            }
        });

        CompletableFuture<Void> older = CompletableFuture.runAsync(
                () -> channel.receive(versioned(1, ReplaySettings.newBuilder().setEnabled(true).build())), Gate.NEW_THREAD);
        olderSetting.awaitEntered();
        CompletableFuture<Void> newer = CompletableFuture.runAsync(
                () -> channel.receive(versioned(2, ReplaySettings.getDefaultInstance())), Gate.NEW_THREAD);
        assertThrows(TimeoutException.class, () -> newer.get(200, TimeUnit.MILLISECONDS));
        olderSetting.open();

        CompletableFuture.allOf(older, newer).get(5, TimeUnit.SECONDS);
        assertEquals(Arrays.asList(true, false), appliedReplays);
    }

    @Test
    void theStatusCarriesTheEffectiveMemoryBudget() {
        FeatureStatus status = FeatureStatus.of(new ServerFeatureFacts(true, true, false, Collections.<String>emptyList(), 48), null);

        assertEquals(48, status.toProto().getReplayMemoryBudgetMb());
        assertFalse(status.toProto().getServerFeaturesAbsent());
        assertEquals(0, new ServerFeatureFacts(true, true, false, Collections.<String>emptyList(), -1).getReplayMemoryBudgetMb());
    }

    @Test
    void theStatusKeepsOnlyBoundedAnticheatNames() {
        List<String> names = new ArrayList<>(Collections.nCopies(10, "GrimAC"));
        names.add(0, "x".repeat(40));

        ServerFeatureFacts facts = new ServerFeatureFacts(true, false, true, names, 64);

        assertEquals(ServerFeatureFacts.MAX_DETECTED, facts.getDetectedAnticheats().size());
        assertEquals("GrimAC", FeatureStatus.of(facts, null).toProto().getDetectedAnticheats(0));
    }

    @Test
    void aVoiceOnlyStatusReportsNoReplayOrAnticheatFacts() {
        ServerFeatureStatus status = FeatureStatus.voiceOnly(VoiceStatus.NONE).toProto();

        assertTrue(status.getServerFeaturesAbsent());
        assertTrue(status.hasVoice());
        assertFalse(status.getReplaysSupported());
        assertEquals(0, status.getDetectedAnticheatsCount());
    }

    @Test
    void aVoiceChangeWithoutReplaySettingsKeepsTheReplaySettingsTheServerHas() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        RecordingTarget target = new RecordingTarget();
        channel.bind(target);

        channel.receive(versioned(3, ReplaySettings.newBuilder().setEnabled(true).build()));
        channel.receive(voiceOnly(VoiceSettings.newBuilder().setVersion(7).setEvidenceEnabled(true).build()));

        assertEquals(1, target.applied.size());
        assertTrue(target.applied.get(0).isReplaysEnabled());
        assertEquals(1, target.voice.size());
        assertTrue(target.voice.get(0).getEvidenceEnabled());
    }

    @Test
    void eachSectionIsVersionedOnItsOwn() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        RecordingTarget target = new RecordingTarget();
        channel.bind(target);

        channel.receive(RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder().setVersion(9)
                .setReplays(ReplaySettings.newBuilder().setEnabled(true)).setVoice(VoiceSettings.newBuilder().setVersion(2)))
                .build());
        channel.receive(voiceOnly(VoiceSettings.newBuilder().setVersion(1).build()));
        channel.receive(RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder().setVersion(4)
                .setReplays(ReplaySettings.getDefaultInstance()).setVoice(VoiceSettings.newBuilder().setVersion(3)))
                .build());

        assertEquals(1, target.applied.size());
        assertTrue(target.applied.get(0).isReplaysEnabled());
        assertEquals(Arrays.asList(2L, 3L), target.voiceVersions());
    }

    @Test
    void voiceSettingsAreReplayedOnBindAndStopAfterUnbind() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        channel.receive(voiceOnly(VoiceSettings.newBuilder().setVersion(1).build()));
        RecordingTarget target = new RecordingTarget();

        channel.bind(target);
        channel.receive(voiceOnly(VoiceSettings.newBuilder().setVersion(2).build()));
        channel.unbind();
        channel.receive(voiceOnly(VoiceSettings.newBuilder().setVersion(3).build()));

        assertEquals(Arrays.asList(1L, 2L), target.voiceVersions());
    }

    @Test
    void theVoiceSettingsCanBeReadWhileTheFeaturesStillApplyThem() throws Exception {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        Gate applying = new Gate();
        channel.bind(new RecordingTarget() {
            @Override
            public void applyVoiceSettings(VoiceSettings settings) {
                applying.pass();
            }
        });

        assertVoiceEvidenceReadableWhile(channel, applying,
                voiceOnly(VoiceSettings.newBuilder().setVersion(1).setEvidenceEnabled(true).build()), true);
    }

    @Test
    void theVoiceSettingsCanBeReadWhileALiveSettingsListenerStillRuns() throws Exception {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        Gate listening = new Gate();
        channel.onLiveSettings(live -> listening.pass());

        assertVoiceEvidenceReadableWhile(channel, listening, liveOnly(1), false);
    }

    private static void assertVoiceEvidenceReadableWhile(FeatureSettingsChannel channel, Gate busy,
                                                         RealtimeEnvelope envelope, boolean expected) throws Exception {
        CompletableFuture<Void> receiving = CompletableFuture.runAsync(() -> channel.receive(envelope), Gate.NEW_THREAD);
        busy.awaitEntered();
        try {
            assertEquals(expected, CompletableFuture.supplyAsync(channel::voiceEvidenceEnabled, Gate.NEW_THREAD)
                    .get(5, TimeUnit.SECONDS));
        } finally {
            busy.open();
        }
        receiving.get(5, TimeUnit.SECONDS);
    }

    @Test
    void liveSummariesReachTheirListenersInVersionOrder() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        List<Long> versions = new ArrayList<>();
        channel.onLiveSettings(live -> versions.add(live.getVersion()));

        channel.receive(liveOnly(4));
        channel.receive(liveOnly(2));
        channel.receive(liveOnly(5));

        assertEquals(Arrays.asList(4L, 5L), versions);
    }

    @Test
    void liveSettingsAndTheWatchListReachTheFeaturesAndAreReplayedOnBind() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        channel.receive(liveOnly(4));
        channel.receive(watchList(2, "8f0c4c9e-5b6a-4a51-9a3f-1d2e3c4b5a69"));
        RecordingTarget target = new RecordingTarget();

        channel.bind(target);
        channel.receive(watchList(1));
        channel.receive(watchList(3));

        assertEquals(1, target.live.size());
        assertEquals(4L, target.live.get(0).getVersion());
        assertEquals(Arrays.asList(2L, 3L), target.watchRevisions());
        assertEquals(1, target.watchLists.get(0).getWatchedUuidsCount());
    }

    @Test
    void featuresBoundWithoutAWatchListWatchNobody() {
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER);
        RecordingTarget target = new RecordingTarget();

        channel.bind(target);

        assertEquals(Collections.singletonList(LiveWatchListEvent.getDefaultInstance()), target.watchLists);
        assertTrue(target.live.isEmpty());
    }

    @Test
    void anUnchangedStatusIsSentAgainOnlyWhenItIsAskedFor() {
        RealtimeConnection connection = mock(RealtimeConnection.class);
        when(connection.isConnected()).thenReturn(true);
        when(connection.send(any())).thenReturn(true);
        FeatureSettingsChannel channel = new FeatureSettingsChannel(LOGGER, () -> true);
        channel.attachTo(connection);

        channel.statusChanged();
        channel.statusChanged();
        verify(connection, times(1)).send(any());

        channel.resendStatus();
        verify(connection, times(2)).send(any());
    }

    @Test
    void theStatusReportsWhetherChatIsLogged() {
        assertTrue(FeatureStatus.WITHOUT_SERVER_FEATURES.withChatLogging(true).toProto().getChatLoggingEnabled());
        assertFalse(FeatureStatus.WITHOUT_SERVER_FEATURES.withChatLogging(false).toProto().getChatLoggingEnabled());
        assertFalse(FeatureStatus.of(new ServerFeatureFacts(true, true, false, Collections.<String>emptyList(), 48), null)
                .toProto().getChatLoggingEnabled());
    }

    private static RealtimeEnvelope liveOnly(long version) {
        return RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder()
                .setLive(LiveSettingsSummary.newBuilder().setVersion(version).setSegmentMinSeconds(1).setSegmentMaxSeconds(1))).build();
    }

    private static RealtimeEnvelope watchList(long revision, String... watched) {
        return RealtimeEnvelope.newBuilder().setLiveWatchList(LiveWatchListEvent.newBuilder().setRevision(revision)
                .addAllWatchedUuids(Arrays.asList(watched))).build();
    }

    private static RealtimeEnvelope voiceOnly(VoiceSettings voice) {
        return RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder().setVoice(voice)).build();
    }

    private static RealtimeEnvelope versioned(long version, ReplaySettings replays) {
        return RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder().setVersion(version).setReplays(replays))
                .build();
    }

    private static RealtimeEnvelope envelope(ReplaySettings replays) {
        return RealtimeEnvelope.newBuilder().setFeatureSettings(FeatureSettingsEvent.newBuilder().setReplays(replays)).build();
    }

    private static final class Gate {
        private static final Executor NEW_THREAD = task -> {
            Thread thread = new Thread(task, "feature-settings-test");
            thread.setDaemon(true);
            thread.start();
        };

        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch opened = new CountDownLatch(1);

        private void pass() {
            entered.countDown();
            try {
                assertTrue(opened.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        private void awaitEntered() throws InterruptedException {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
        }

        private void open() {
            opened.countDown();
        }
    }

    private static class RecordingTarget implements FeatureSettingsTarget {
        private final List<FeatureSettings> applied = new ArrayList<>();
        private final List<VoiceSettings> voice = new ArrayList<>();
        private final List<LiveSettingsSummary> live = new ArrayList<>();
        private final List<LiveWatchListEvent> watchLists = new ArrayList<>();

        @Override
        public void applyFeatureSettings(FeatureSettings settings) {
            applied.add(settings);
        }

        @Override
        public void applyVoiceSettings(VoiceSettings settings) {
            voice.add(settings);
        }

        @Override
        public void applyLiveSettings(LiveSettingsSummary settings) {
            live.add(settings);
        }

        @Override
        public void applyWatchList(LiveWatchListEvent watchList) {
            watchLists.add(watchList);
        }

        private List<Long> watchRevisions() {
            List<Long> revisions = new ArrayList<>();
            for (LiveWatchListEvent watchList : watchLists) revisions.add(watchList.getRevision());
            return revisions;
        }

        private List<Long> voiceVersions() {
            List<Long> versions = new ArrayList<>();
            for (VoiceSettings settings : voice) versions.add(settings.getVersion());
            return versions;
        }

        @Override
        public FeatureStatus featureStatus() {
            return FeatureStatus.of(new ServerFeatureFacts(true, false, false, Collections.<String>emptyList(), 64), null);
        }

        @Override
        public void reportStatusTo(Runnable statusChanged) {
        }
    }
}
