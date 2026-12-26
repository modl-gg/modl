package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.audio.AudioFormatException;
import gg.modl.backend.transcription.audio.SpeechOnlyRequestBuilder;
import gg.modl.backend.transcription.audio.SpeechRequest;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class SpeechTranscripts {
    private SpeechTranscripts() {
    }

    static Optional<SpeechRequest> request(byte[] data, int offset, int size, VoicePluginKind plugin, List<TimeSpan> spans)
        throws AudioFormatException {
        return SpeechOnlyRequestBuilder.build(data, offset, size, VoiceClipFormat.maxPacketBytes(plugin), spans);
    }

    static SpeechTranscript of(TranscriptionConnection connection, TranscriptSegments answer, OffsetTable offsets, List<TimeSpan> spans,
                               List<String> hints) {
        TranscriptionProviderDefinition provider = connection.provider();
        TranscriptionCapabilities observed = provider.capabilities().observedIn(answer.segmented(), answer.scored());
        String language = answer.language();
        List<TranscriptLine> lines = SegmentFilter.filter(onClipTimeline(answer, offsets, observed), new SegmentFilter.Context(
            SpeechSpans.totalMs(spans), HintTokens.of(hints), connection.languages(), language, observed));
        String model = connection.model();
        return new SpeechTranscript(provider.id(), model == null ? "" : model,
            language == null || language.isBlank() ? null : SegmentFilter.primary(language), observed.segmentTimestamps(),
            observed.speechProbability(), observed.modelTranscriber(), lines);
    }

    private static List<Segment> onClipTimeline(TranscriptSegments answer, OffsetTable offsets, TranscriptionCapabilities observed) {
        boolean measured = observed.segmentTimestamps() && !observed.modelTranscriber();
        List<Segment> mapped = new ArrayList<>(answer.segments().size());
        for (Segment segment : answer.segments()) {
            if (measured && segment.startMs() >= offsets.requestDurationMs()) {
                continue;
            }
            long start = offsets.toClipMs(segment.startMs());
            long end = Math.max(start, offsets.toClipMs(segment.endMs()));
            mapped.add(new Segment(start, end, segment.text(), segment.scores()));
        }
        return mapped;
    }
}
