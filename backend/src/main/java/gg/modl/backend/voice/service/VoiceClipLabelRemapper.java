package gg.modl.backend.voice.service;

import gg.modl.backend.voice.repository.VoiceClipLabelRepository;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceClipLabelRemapper implements ClipTracksRewritten {
    private final VoiceClipLabelRepository labels;

    @Override
    public void tracksRewritten(String clipId, TrackRemap remap) {
        labels.deleteTracks(clipId, remap.removed());
        for (Map.Entry<Integer, Integer> moved : remap.kept().entrySet()) {
            if (!moved.getKey().equals(moved.getValue())) {
                labels.moveTrack(clipId, moved.getKey(), moved.getValue());
            }
        }
    }
}
