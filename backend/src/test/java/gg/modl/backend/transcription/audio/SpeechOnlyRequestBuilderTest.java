package gg.modl.backend.transcription.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SpeechOnlyRequestBuilderTest {
    private static final long SPEECH_START_MS = 200;
    private static final byte[] ARCHIVE = VoiceTestClips.staffTargetOnly();

    @Test
    void overlappingAndTouchingSpansBecomeOneSection() throws Exception {
        SpeechRequest request = request(new TimeSpan(300, 400), new TimeSpan(200, 300), new TimeSpan(350, 500)).orElseThrow();

        assertThat(request.offsets().sections()).isEqualTo(1);
        assertThat(request.durationMs()).isEqualTo(300);
        assertThat(request.offsets().toClipMs(0)).isEqualTo(SPEECH_START_MS);
    }

    @Test
    void separateSpansAreJoinedInOneRequestWithAPauseBetweenThem() throws Exception {
        SpeechRequest request = request(new TimeSpan(200, 300), new TimeSpan(600, 700)).orElseThrow();

        assertThat(request.offsets().sections()).isEqualTo(2);
        assertThat(request.durationMs()).isEqualTo(200 + SpeechOnlyTrackWriter.JOIN_MS);
        assertThat(request.offsets().toClipMs(100 + SpeechOnlyTrackWriter.JOIN_MS)).isEqualTo(600);
    }

    @Test
    void emptySpansAddNothing() throws Exception {
        SpeechRequest request = request(new TimeSpan(250, 250), new TimeSpan(200, 240), new TimeSpan(600, 600)).orElseThrow();

        assertThat(request.offsets().sections()).isEqualTo(1);
        assertThat(request.durationMs()).isEqualTo(40);
        assertThat(SpeechSpans.merged(List.of(new TimeSpan(5, 5), new TimeSpan(10, 20)))).containsExactly(new TimeSpan(10, 20));
    }

    @Test
    void spansWithoutAPacketMakeNoRequest() throws Exception {
        assertThat(request(new TimeSpan(2_500, 3_000))).isEmpty();
        assertThat(request(new TimeSpan(300, 300))).isEmpty();
        assertThat(request()).isEmpty();
    }

    @Test
    void aTrackThatIsNotOpusIsRefused() {
        assertThatThrownBy(() -> SpeechOnlyRequestBuilder.build(new byte[64], 0, 64, VoiceLimits.MAX_SVC_PACKET_BYTES,
            List.of(new TimeSpan(0, 100)))).isInstanceOf(AudioFormatException.class);
    }

    private static Optional<SpeechRequest> request(TimeSpan... spans) throws Exception {
        ArchiveEntry track = VoiceClipScan.scan(ARCHIVE).track(0);
        return SpeechOnlyRequestBuilder.build(ARCHIVE, track.dataOffset(), track.size(), VoiceLimits.MAX_SVC_PACKET_BYTES, List.of(spans));
    }
}
