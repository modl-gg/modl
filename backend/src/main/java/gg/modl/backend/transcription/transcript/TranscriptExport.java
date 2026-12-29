package gg.modl.backend.transcription.transcript;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.voice.service.TrackTranscriptExport;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptExport implements TrackTranscriptExport {
    private final VoiceTranscriptRepository transcripts;
    private final UnitOfWork unitOfWork;

    @Override
    public Map<String, Map<Integer, ExportedTranscript>> byClipAndTrack(Collection<String> clipIds) {
        Map<String, List<VoiceTranscript>> found = unitOfWork.read(() -> transcripts.findByClips(clipIds));
        return clipIds.stream().distinct().collect(Collectors.toMap(Function.identity(),
            clipId -> byTrack(found.getOrDefault(clipId, List.of()))));
    }

    private static Map<Integer, ExportedTranscript> byTrack(List<VoiceTranscript> clipTranscripts) {
        return clipTranscripts.stream().collect(Collectors.toMap(VoiceTranscript::trackIndex, TranscriptExport::exported));
    }

    private static ExportedTranscript exported(VoiceTranscript transcript) {
        return new ExportedTranscript(transcript.provider(), transcript.model(), transcript.language(), transcript.lines().stream()
            .map(line -> new Line(line.startMs(), line.endMs(), line.text(), line.lowConfidence()))
            .toList());
    }
}
