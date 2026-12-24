package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import gg.modl.proto.modl.v1.LiveVoiceMode;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.voice.recording.MicActivityMeter;
import gg.modl.voice.recording.VoiceSegment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveVoiceTest {
    private static final UUID WATCHED = UUID.fromString("8f0c4c9e-5b6a-4a51-9a3f-1d2e3c4b5a69");
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("modl-test"));

    private final RecordedSegments recorded = new RecordedSegments();
    private final RecordingVoiceApi backend = new RecordingVoiceApi();
    private final MicActivityMeter meter = new MicActivityMeter();
    private final FakeSpeech speech = new FakeSpeech();
    private long now;
    private final LiveVoice live = new LiveVoice(speech, meter,
            new LiveSegmentUploader(() -> backend, () -> "survival", "1.21.11", VoicePlugin::getDefaultInstance, LOGGER),
            new DisruptiveMicrophoneReports(() -> backend, () -> "survival", LOGGER), () -> now);

    @AfterEach
    void stop() {
        recorded.close();
    }

    @Test
    void theWatchListCountsOnlyWhileLiveVoiceRuns() {
        live.apply(LiveWatchListEvent.newBuilder().setRevision(1).addWatchedUuids(WATCHED.toString()).setEveryone(true).build());
        assertTrue(speech.watched.isEmpty());
        assertFalse(speech.everyone);

        live.apply(settings(LiveVoiceMode.LIVE_VOICE_MODE_MEASURE));
        assertEquals(Collections.singleton(WATCHED), speech.watched);
        assertTrue(speech.everyone);
        assertTrue(speech.listening);
        assertEquals(10_000L, speech.minMs);
        assertEquals(30_000L, speech.maxMs);

        live.apply(settings(LiveVoiceMode.LIVE_VOICE_MODE_OFF));
        assertTrue(speech.watched.isEmpty());
        assertFalse(speech.everyone);
        assertFalse(speech.listening);
    }

    @Test
    void aTickSendsTheSegmentsAndTheOpenMicrophones() {
        live.apply(settings(LiveVoiceMode.LIVE_VOICE_MODE_OBSERVE));
        speech.ready.add(recorded.spokenBy(WATCHED));
        for (long at = 0; at < 70_000; at += 20) meter.onPacket(WATCHED, 120, at);
        now = 71_000;

        live.tick();

        assertEquals(1, backend.segments.size());
        assertEquals(1, backend.microphones.size());
        assertEquals(WATCHED, backend.microphones.get(0).get(0).getPlayer());
        assertEquals("survival", backend.microphones.get(0).get(0).getServerName());
    }

    @Test
    void nothingIsSentWhileLiveVoiceIsOff() {
        live.apply(settings(LiveVoiceMode.LIVE_VOICE_MODE_OFF));
        for (long at = 0; at < 70_000; at += 20) meter.onPacket(WATCHED, 120, at);
        now = 71_000;

        live.tick();

        assertTrue(backend.segments.isEmpty());
        assertTrue(backend.microphones.isEmpty());
    }

    private static LiveSettingsSummary settings(LiveVoiceMode mode) {
        return LiveSettingsSummary.newBuilder().setVersion(1).setVoiceMode(mode).setSegmentMinSeconds(10).setSegmentMaxSeconds(30).build();
    }

    private static final class FakeSpeech implements LiveSpeechSource {
        private final List<VoiceSegment> ready = new ArrayList<>();
        private Set<UUID> watched = Collections.emptySet();
        private boolean everyone;
        private boolean listening;
        private long minMs;
        private long maxMs;

        @Override
        public void listenLive(boolean live) {
            listening = live;
        }

        @Override
        public boolean liveActive() {
            return listening;
        }

        @Override
        public void segmentLengths(long shortest, long longest) {
            minMs = shortest;
            maxMs = longest;
        }

        @Override
        public void watch(Set<UUID> players, boolean all) {
            watched = players;
            everyone = all;
        }

        @Override
        public List<VoiceSegment> segments() {
            List<VoiceSegment> taken = new ArrayList<>(ready);
            ready.clear();
            return taken;
        }
    }
}
