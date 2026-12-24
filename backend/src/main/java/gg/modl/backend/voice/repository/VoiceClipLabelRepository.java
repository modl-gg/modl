package gg.modl.backend.voice.repository;

import gg.modl.backend.voice.data.VoiceClipLabel;
import java.util.Collection;
import java.util.List;

public interface VoiceClipLabelRepository {
    void save(VoiceClipLabel label);

    List<VoiceClipLabel> findByClip(String clipId);

    int deleteTracks(String clipId, Collection<Integer> trackIndexes);

    void moveTrack(String clipId, int fromIndex, int toIndex);
}
