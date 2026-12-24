package gg.modl.backend.transcription.transcript;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.voice.service.TrackTranscriptExport;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptExport implements TrackTranscriptExport {
    private final VoiceTranscriptRepository transcripts;
    private final UnitOfWork unitOfWork;

    @Override
    public Map<TrackKey, ExportedTranscript> transcripts(Collection<String> clipIds) {
        if (clipIds.isEmpty()) {
            return Map.of();
        }
        return unitOfWork.read(() -> transcripts.findByClips(clipIds)).values().stream()
            .flatMap(List::stream)
            .collect(Collectors.toMap(transcript -> new TrackKey(transcript.clipId(), transcript.trackIndex()), TranscriptExport::exported,
                (first, second) -> first));
    }

    private static ExportedTranscript exported(VoiceTranscript transcript) {
        return new ExportedTranscript(transcript.provider(), transcript.model(), transcript.language(), transcript.lines().stream()
            .map(line -> new Line(line.startMs(), line.endMs(), line.text(), line.lowConfidence()))
            .toList());
    }
}
