package gg.modl.backend.transcription.transcript;

import gg.modl.backend.transcription.job.TranscriptionJobRepository;
import gg.modl.backend.voice.service.ClipTracksRewritten;
import gg.modl.backend.voice.service.TrackRemap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TranscriptTrackRemapper implements ClipTracksRewritten {
    private final VoiceTranscriptRepository transcripts;
    private final TranscriptionJobRepository jobs;

    @Override
    public void tracksRewritten(String clipId, TrackRemap remap) {
        transcripts.deleteTracks(clipId, remap.removed());
        jobs.deleteTracks(clipId, remap.removed());
        for (Map.Entry<Integer, Integer> moved : remap.kept().entrySet()) {
            if (!moved.getKey().equals(moved.getValue())) {
                transcripts.moveTrack(clipId, moved.getKey(), moved.getValue());
                jobs.moveTrack(clipId, moved.getKey(), moved.getValue());
            }
        }
    }
}
