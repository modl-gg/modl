package gg.modl.backend.transcription.transcript;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.voice.service.TrackTranscriptExport;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptExport implements TrackTranscriptExport {
    private final VoiceTranscriptRepository transcripts;
    private final UnitOfWork unitOfWork;

    @Override
    public Optional<ExportedTranscript> transcript(String clipId, int trackIndex) {
        return unitOfWork.read(() -> transcripts.findByClip(clipId)).stream()
            .filter(transcript -> transcript.trackIndex() == trackIndex)
            .findFirst()
            .map(transcript -> new ExportedTranscript(transcript.provider(), transcript.model(), transcript.language(),
                transcript.lines().stream()
                    .map(line -> new Line(line.startMs(), line.endMs(), line.text(), line.lowConfidence()))
                    .toList()));
    }
}
