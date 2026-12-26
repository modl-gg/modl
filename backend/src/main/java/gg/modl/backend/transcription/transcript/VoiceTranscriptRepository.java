package gg.modl.backend.transcription.transcript;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface VoiceTranscriptRepository {
    void save(VoiceTranscript transcript);

    List<VoiceTranscript> findByClip(String clipId);

    Map<String, List<VoiceTranscript>> findByClips(Collection<String> clipIds);

    Map<String, Map<Integer, Boolean>> transcribedTracks(Collection<String> clipIds);

    int deleteTracks(String clipId, Collection<Integer> trackIndexes);

    void moveTrack(String clipId, int fromIndex, int toIndex);
}
