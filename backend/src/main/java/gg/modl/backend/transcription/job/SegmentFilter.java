package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceLimits;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class SegmentFilter {
    public static final double DROP_NO_SPEECH = 0.6;
    public static final double LOW_CONFIDENCE_NO_SPEECH = 0.5;
    static final double LOW_AVERAGE_LOG_PROBABILITY = -1.0;
    static final double LOW_CONFIDENCE = 0.5;
    static final double DROP_HINT_SHARE = 0.8;
    static final double MOSTLY_HINT_SHARE = 0.5;
    static final long OUTSIDE_SPEECH_TOLERANCE_MS = 1_000;
    public static final int MAX_LINES = 1_024;
    static final List<String> ARTIFACTS = List.of(
        "thanks for watching",
        "thank you for watching",
        "thanks for watching and see you next time",
        "thank you so much for watching",
        "please subscribe",
        "like and subscribe",
        "subscribe to my channel",
        "please like and subscribe",
        "amara org");
    static final List<String> ARTIFACT_PREFIXES = List.of(
        "subtitles by",
        "captions by",
        "transcribed by",
        "translated by",
        "transcription by");

    private static final Map<String, String> LANGUAGE_NAMES = languageNames();

    private SegmentFilter() {
    }

    public record Context(
        List<TimeSpan> speechSpans,
        long speechMs,
        Set<String> hintTokens,
        List<String> expectedLanguages,
        @Nullable String detectedLanguage,
        TranscriptionCapabilities capabilities
    ) {
        public Context {
            speechSpans = List.copyOf(speechSpans);
            hintTokens = Set.copyOf(hintTokens);
            expectedLanguages = List.copyOf(expectedLanguages);
        }
    }

    public static List<TranscriptLine> filter(List<Segment> segments, Context context) {
        long budget = (long) VoiceLimits.MAX_TRANSCRIPT_CHARS_PER_SPEECH_SECOND * Math.max(1, Math.ceilDiv(context.speechMs(), 1000L));
        boolean unexpectedLanguage = unexpectedLanguage(context);
        List<TranscriptLine> lines = new ArrayList<>();
        long used = 0;
        for (Segment segment : segments) {
            String text = segment.text().strip();
            if (text.isEmpty() || dropped(segment, text, context, unexpectedLanguage)) {
                continue;
            }
            long remaining = budget - used;
            if (remaining <= 0 || lines.size() == MAX_LINES) {
                break;
            }
            String kept = text.length() > remaining ? text.substring(0, (int) remaining).strip() : text;
            if (kept.isEmpty()) {
                break;
            }
            used += kept.length();
            double hintShare = HintTokens.share(kept, context.hintTokens());
            lines.add(new TranscriptLine(lines.size(), segment.startMs(), Math.max(segment.startMs(), segment.endMs()), kept,
                segment.noSpeechProb(), lowConfidence(segment, context.capabilities()), hintShare > MOSTLY_HINT_SHARE));
        }
        return List.copyOf(lines);
    }

    static boolean dropped(Segment segment, String text, Context context, boolean unexpectedLanguage) {
        Double noSpeech = segment.noSpeechProb();
        if (noSpeech != null && noSpeech >= DROP_NO_SPEECH) {
            return true;
        }
        if (artifact(text)) {
            return true;
        }
        if (context.capabilities().segmentTimestamps() && outsideSpeech(segment, context.speechSpans())) {
            return true;
        }
        if (HintTokens.share(text, context.hintTokens()) >= DROP_HINT_SHARE) {
            return true;
        }
        return unexpectedLanguage && uncertain(segment);
    }

    static boolean artifact(String text) {
        String normalized = HintTokens.normalized(text);
        return ARTIFACTS.contains(normalized) || ARTIFACT_PREFIXES.stream().anyMatch(normalized::startsWith);
    }

    static boolean outsideSpeech(Segment segment, List<TimeSpan> spans) {
        long start = segment.startMs();
        long end = Math.max(start, segment.endMs());
        return spans.stream().noneMatch(span -> span.startMs() - OUTSIDE_SPEECH_TOLERANCE_MS <= end
            && span.endMs() + OUTSIDE_SPEECH_TOLERANCE_MS >= start);
    }

    static boolean lowConfidence(Segment segment, TranscriptionCapabilities capabilities) {
        if (!capabilities.speechProbability() || capabilities.modelTranscriber()) {
            return true;
        }
        Double noSpeech = segment.noSpeechProb();
        return noSpeech == null || noSpeech >= LOW_CONFIDENCE_NO_SPEECH || uncertain(segment);
    }

    private static boolean uncertain(Segment segment) {
        Double averageLogProbability = segment.avgLogProb();
        Double confidence = segment.confidence();
        if (averageLogProbability == null && confidence == null) {
            return true;
        }
        return (averageLogProbability != null && averageLogProbability < LOW_AVERAGE_LOG_PROBABILITY)
            || (confidence != null && confidence < LOW_CONFIDENCE);
    }

    private static boolean unexpectedLanguage(Context context) {
        String detected = context.detectedLanguage();
        if (detected == null || context.expectedLanguages().isEmpty()) {
            return false;
        }
        String primary = primary(detected);
        return context.expectedLanguages().stream().map(SegmentFilter::primary).noneMatch(primary::equals);
    }

    static String primary(String language) {
        String lowered = language.strip().toLowerCase(Locale.ROOT);
        int dash = lowered.indexOf('-');
        int underscore = lowered.indexOf('_');
        int cut = dash < 0 ? underscore : underscore < 0 ? dash : Math.min(dash, underscore);
        String subtag = cut < 0 ? lowered : lowered.substring(0, cut);
        return LANGUAGE_NAMES.getOrDefault(subtag, subtag);
    }

    private static Map<String, String> languageNames() {
        Map<String, String> names = new HashMap<>();
        for (String code : Locale.getISOLanguages()) {
            String name = Locale.of(code).getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && !name.equals(code)) {
                names.putIfAbsent(name, code);
            }
        }
        return Map.copyOf(names);
    }
}
