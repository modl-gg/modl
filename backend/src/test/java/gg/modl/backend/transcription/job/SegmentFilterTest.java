package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.transcription.protocol.TranscriptSegments.Scores;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.voice.format.VoiceLimits;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class SegmentFilterTest {
    private static final TranscriptionCapabilities WHISPER = new TranscriptionCapabilities(true, true, false, false);
    private static final TranscriptionCapabilities MODEL = new TranscriptionCapabilities(false, false, true, false);

    @Test
    void confidentSpeechIsKeptAndNumbered() {
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(segment(0, 2_000, "you are terrible", 0.05, -0.2),
            segment(2_000, 4_000, "stop it", 0.1, -0.3)), context(WHISPER, Set.of(), null));

        assertThat(lines).extracting(TranscriptLine::index, TranscriptLine::text).containsExactly(
            tuple(0, "you are terrible"), tuple(1, "stop it"));
        assertThat(lines).noneMatch(TranscriptLine::lowConfidence);
    }

    @Test
    void silenceAndArtifactsAreDropped() {
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(
            segment(0, 1_000, "nothing", SegmentFilter.DROP_NO_SPEECH, -0.2),
            segment(1_000, 2_000, "Thanks for watching!", 0.01, -0.2),
            segment(1_000, 2_000, "Subtitles by the community", 0.01, -0.2),
            segment(2_000, 3_000, "kept", 0.01, -0.2)), context(WHISPER, Set.of(), null));

        assertThat(lines).extracting(TranscriptLine::text).containsExactly("kept");
    }

    @Test
    void linesMadeOfHintsAreDroppedOrMarked() {
        Set<String> hints = HintTokens.of(List.of("Steve", "Survival", "creeper"));
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(
            segment(0, 1_000, "Steve Survival creeper", 0.01, -0.2),
            segment(1_000, 2_000, "Steve creeper you idiot", 0.01, -0.2),
            segment(2_000, 3_000, "Steve you absolute idiot", 0.01, -0.2)), context(WHISPER, hints, null));

        assertThat(lines).extracting(TranscriptLine::text, TranscriptLine::mostlyHintTerms).containsExactly(
            tuple("Steve creeper you idiot", false),
            tuple("Steve you absolute idiot", false));
        assertThat(SegmentFilter.filter(List.of(segment(0, 1_000, "Steve creeper idiot", 0.01, -0.2)), context(WHISPER, hints, null)))
            .extracting(TranscriptLine::mostlyHintTerms).containsExactly(true);
    }

    @Test
    void aModelTranscriberIsAlwaysLowConfidence() {
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(new Segment(0, 0, "you are terrible", Scores.NONE)),
            context(MODEL, Set.of(), null));

        assertThat(lines).singleElement().satisfies(line -> assertThat(line.lowConfidence()).isTrue());
    }

    @Test
    void uncertainSegmentsInAnUnexpectedLanguageAreDropped() {
        List<Segment> segments = List.of(segment(0, 1_000, "bonjour", 0.01, -1.5), segment(1_000, 2_000, "salut", 0.01, -0.1));

        assertThat(SegmentFilter.filter(segments, context(WHISPER, Set.of(), "french"))).extracting(TranscriptLine::text)
            .containsExactly("salut");
        assertThat(SegmentFilter.filter(segments, context(WHISPER, Set.of(), "en"))).hasSize(2);
        assertThat(SegmentFilter.primary("en-GB")).isEqualTo("en");
        assertThat(SegmentFilter.primary("English")).isEqualTo("en");
    }

    @Test
    void theTranscriptIsBoundedBySpeechTime() {
        String longText = "a".repeat(10_000);
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(segment(0, 1_000, longText, 0.01, -0.2),
            segment(1_000, 2_000, "more", 0.01, -0.2)), new SegmentFilter.Context(1_000, Set.of(), List.of(), null, WHISPER));

        assertThat(lines).hasSize(1);
        assertThat(lines.getFirst().text().length()).isLessThan(longText.length());
    }

    @Test
    void theBudgetCountsCharactersSoATextOfEmojiIsNeitherHalvedNorCutEarly() {
        String withinBudget = "\uD83D\uDE00".repeat(VoiceLimits.MAX_TRANSCRIPT_CHARS_PER_SPEECH_SECOND);
        List<TranscriptLine> lines = SegmentFilter.filter(List.of(segment(0, 1_000, withinBudget + "\uD83D\uDE00", 0.01, -0.2)),
            new SegmentFilter.Context(1_000, Set.of(), List.of(), null, WHISPER));

        assertThat(lines).singleElement().satisfies(line -> assertThat(line.text()).isEqualTo(withinBudget));
    }

    private static SegmentFilter.Context context(TranscriptionCapabilities capabilities, Set<String> hints, @Nullable String detected) {
        return new SegmentFilter.Context(10_000, hints, List.of("en"), detected, capabilities);
    }

    private static Segment segment(long start, long end, String text, double noSpeech, double averageLogProbability) {
        return new Segment(start, end, text, Scores.whisper(noSpeech, averageLogProbability));
    }
}
