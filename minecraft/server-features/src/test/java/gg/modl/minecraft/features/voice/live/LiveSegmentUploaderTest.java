package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveSegmentUploaderTest {
    private static final VoicePlugin PLUGIN = VoicePlugin.newBuilder()
            .setKind(VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT).setVersion("2.6.27").build();

    private final RecordedSegments recorded = new RecordedSegments();
    private final RecordingVoiceApi backend = new RecordingVoiceApi();
    private @Nullable VoiceApi connected = backend;
    private final LiveSegmentUploader uploader = new LiveSegmentUploader(() -> connected, () -> "survival", "1.21.11", () -> PLUGIN,
            PluginLogger.fromJul(Logger.getLogger("modl-test")));

    @AfterEach
    void stop() {
        recorded.close();
    }

    @Test
    void aSegmentIsSentWithItsOriginAndReleasedOnceAnswered() {
        UUID speaker = speaker(1);

        uploader.offer(recorded.spokenBy(speaker));

        assertEquals(1, backend.segments.size());
        assertEquals(speaker, backend.segments.get(0).getSpeaker());
        assertEquals("survival", backend.segments.get(0).getServerName());
        assertEquals("VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT", backend.segments.get(0).getVoicePluginKind());
        assertEquals(RecordedSegments.START_MS, backend.segments.get(0).getStartedAtMs());
        assertTrue(recorded.reservedBytes() > 0);

        backend.answers.get(0).complete(null);

        assertEquals(0, recorded.reservedBytes());
    }

    @Test
    void aRefusedSegmentIsReleasedAndNeverSentAgain() {
        uploader.offer(recorded.spokenBy(speaker(1)));

        backend.answers.get(0).completeExceptionally(new IllegalStateException("refused"));

        assertEquals(1, backend.segments.size());
        assertEquals(0, recorded.reservedBytes());
    }

    @Test
    void onlyTwoSegmentsAreInFlightAndTheOldestWaitingOneIsDropped() {
        int offered = LiveSegmentUploader.MAX_IN_FLIGHT + LiveSegmentUploader.MAX_PENDING + 1;
        for (int index = 1; index <= offered; index++) uploader.offer(recorded.spokenBy(speaker(index)));
        assertEquals(LiveSegmentUploader.MAX_IN_FLIGHT, backend.segments.size());

        for (int index = 0; index < backend.answers.size(); index++) backend.answers.get(index).complete(null);

        assertEquals(offered - 1, backend.segments.size());
        assertTrue(backend.segments.stream()
                .noneMatch(sent -> sent.getSpeaker().equals(speaker(LiveSegmentUploader.MAX_IN_FLIGHT + 1))));
        assertEquals(0, recorded.reservedBytes());
    }

    @Test
    void segmentsAreReleasedWhileThePanelIsOutOfReachAndAfterTheStop() {
        connected = null;
        uploader.offer(recorded.spokenBy(speaker(1)));
        assertEquals(0, recorded.reservedBytes());

        connected = backend;
        uploader.stop();
        uploader.offer(recorded.spokenBy(speaker(2)));

        assertTrue(backend.segments.isEmpty());
        assertEquals(0, recorded.reservedBytes());
    }

    private static UUID speaker(int number) {
        return new UUID(0L, number);
    }
}
