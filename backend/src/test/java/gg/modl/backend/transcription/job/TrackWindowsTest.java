package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.voice.format.TimeSpan;
import java.util.List;
import org.junit.jupiter.api.Test;

class TrackWindowsTest {
    private static final long CLIP_MS = 60_000;

    @Test
    void contextSpeechIsKeptOnlyNearTheTargetsLines() {
        VoiceTrack context = track(new TimeSpan(1_000, 3_000), new TimeSpan(20_000, 22_000), new TimeSpan(40_000, 41_000));
        List<TranscriptLine> target = List.of(line(24_000, 26_000));

        assertThat(TrackWindows.nearTargetSpeech(context, target, CLIP_MS)).containsExactly(new TimeSpan(20_000, 22_000));
    }

    @Test
    void contextSpeechIsCutAtTheWindowEdge() {
        VoiceTrack context = track(new TimeSpan(0, 30_000));

        assertThat(TrackWindows.nearTargetSpeech(context, List.of(line(10_000, 12_000)), CLIP_MS))
            .containsExactly(new TimeSpan(10_000 - TrackWindows.CONTEXT_MARGIN_MS, 12_000 + TrackWindows.CONTEXT_MARGIN_MS));
    }

    @Test
    void withoutTargetLinesNoContextIsSent() {
        assertThat(TrackWindows.nearTargetSpeech(track(new TimeSpan(0, 30_000)), List.of(), CLIP_MS)).isEmpty();
    }

    @Test
    void emptySpansAreIgnoredAndTouchingSpansMerge() {
        VoiceTrack track = track(new TimeSpan(0, 1_000), new TimeSpan(1_000, 2_000), new TimeSpan(5_000, 5_000));

        assertThat(TrackWindows.speech(track)).containsExactly(new TimeSpan(0, 2_000));
    }

    private static TranscriptLine line(long start, long end) {
        return new TranscriptLine(0, start, end, "words", 0.01, false, false);
    }

    private static VoiceTrack track(TimeSpan... spans) {
        VoiceTrack.Builder builder = VoiceTrack.newBuilder();
        for (TimeSpan span : spans) {
            builder.addSpans(VoiceSpan.newBuilder().setStartMs((int) span.startMs()).setEndMs((int) span.endMs()));
        }
        return builder.build();
    }
}
