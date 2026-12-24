package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.audio.AudioFormatException;
import gg.modl.backend.transcription.audio.SpeechOnlyRequestBuilder;
import gg.modl.backend.transcription.audio.SpeechRequest;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.transcription.audio.TranscriptionAudioPreparer;
import gg.modl.backend.transcription.protocol.TranscriptSegments;
import gg.modl.backend.transcription.protocol.TranscriptSegments.Segment;
import gg.modl.backend.transcription.provider.TranscriptionCapabilities;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionInput;
import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class SpeechTranscripts {
    private SpeechTranscripts() {
    }

    static List<SpeechRequest> requests(TranscriptionProviderDefinition provider, byte[] data, int offset, int size,
                                        VoicePluginKind plugin, List<TimeSpan> spans) throws AudioFormatException {
        long maxRequestMs = provider.input() == TranscriptionInput.WAV_ONLY
            ? TranscriptionAudioPreparer.wavSeconds(provider) * 1000L
            : provider.limits().maxRequestSeconds() * 1000L;
        if (maxRequestMs <= 0) {
            throw new AudioFormatException("the provider accepts no audio");
        }
        return SpeechOnlyRequestBuilder.build(data, offset, size, VoiceClipFormat.maxPacketBytes(plugin), spans, maxRequestMs,
            provider.limits().maxRequestBytes());
    }

    static List<Segment> onClipTimeline(TranscriptSegments result, OffsetTable offsets) {
        List<Segment> mapped = new ArrayList<>(result.segments().size());
        for (Segment segment : result.segments()) {
            long start = offsets.toClipMs(segment.startMs());
            long end = Math.max(start, offsets.toClipMs(segment.endMs()));
            mapped.add(new Segment(start, end, segment.text(), segment.scores()));
        }
        return mapped;
    }

    static SpeechTranscript of(TranscriptionConnection connection, List<Segment> segments, List<TimeSpan> spans, List<String> hints,
                               @Nullable String language) {
        TranscriptionProviderDefinition provider = connection.provider();
        TranscriptionCapabilities capabilities = provider.capabilities();
        List<TranscriptLine> lines = SegmentFilter.filter(segments, new SegmentFilter.Context(spans, SpeechSpans.totalMs(spans),
            HintTokens.of(hints), connection.languages(), language, capabilities));
        String model = connection.model();
        return new SpeechTranscript(provider.id(), model == null ? "" : model,
            language == null || language.isBlank() ? null : SegmentFilter.primary(language), capabilities.segmentTimestamps(),
            capabilities.speechProbability(), capabilities.modelTranscriber(), lines);
    }
}
