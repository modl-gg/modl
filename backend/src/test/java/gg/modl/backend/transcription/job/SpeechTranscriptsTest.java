package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.audio.SpeechRequest;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Scores;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.voice.VoiceTestClips;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SpeechTranscriptsTest {
    private static final List<TimeSpan> SPANS = List.of(new TimeSpan(200, 700));
    private static final Scores CONFIDENT = Scores.whisper(0.01, -0.2);
    private SpeechRequest request;

    @BeforeEach
    void cutTheSpeech() throws Exception {
        byte[] archive = VoiceTestClips.staffTargetOnly();
        ArchiveEntry track = VoiceClipScan.scan(archive).track(0);
        request = SpeechTranscripts.request(archive, track.dataOffset(), track.size(), VoicePluginKind.VOICE_PLUGIN_KIND_SIMPLE_VOICE_CHAT,
            SPANS).orElseThrow();
    }

    @Test
    void aMeasuredSegmentPastTheEndOfTheAudioIsDroppedAndOneInsideIsPlacedOnTheClip() {
        SpeechTranscript transcript = transcript("speaches", new TranscriptSegments(List.of(
            new Segment(100, 300, "you are terrible", CONFIDENT),
            new Segment(request.durationMs(), request.durationMs() + 400, "see you", CONFIDENT)), "en", true));

        assertThat(transcript.lines()).singleElement().satisfies(line -> {
            assertThat(line.text()).isEqualTo("you are terrible");
            assertThat(line.startMs()).isEqualTo(300);
            assertThat(line.endMs()).isEqualTo(500);
        });
        assertThat(transcript.segmentTimestamps()).isTrue();
        assertThat(transcript.speechProbability()).isTrue();
    }

    @Test
    void theTimesOfALanguageModelAreAnEstimateSoItsTextIsKept() {
        SpeechTranscript transcript = transcript("gemini", new TranscriptSegments(List.of(
            new Segment(request.durationMs() + 100, request.durationMs() + 400, "see you", Scores.NONE)), "en", true));

        assertThat(transcript.lines()).extracting(TranscriptLine::text).containsExactly("see you");
    }

    @Test
    void aPlainAnswerProvesNeitherTimestampsNorSpeech() {
        SpeechTranscript transcript = transcript("openai", new TranscriptSegments(List.of(
            new Segment(0, request.durationMs(), "you are terrible", Scores.NONE)), null, false));

        assertThat(transcript.segmentTimestamps()).isFalse();
        assertThat(transcript.speechProbability()).isFalse();
        assertThat(transcript.lines()).singleElement().satisfies(line -> assertThat(line.lowConfidence()).isTrue());
    }

    private SpeechTranscript transcript(String provider, TranscriptSegments answer) {
        TranscriptionConnection connection = new TranscriptionConnection(TranscriptionFixtures.CATALOG.find(provider).orElseThrow(),
            URI.create("http://127.0.0.1:9/v1"), null, "model", List.of());
        return SpeechTranscripts.of(connection, answer, request.offsets(), SPANS, List.of());
    }
}
