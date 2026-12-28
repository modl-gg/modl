package gg.modl.backend.voice.service;

import gg.modl.backend.media.access.MediaAccessEntry;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipLabel;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record VoiceClipDetails(
    VoiceClip clip,
    List<VoiceClipSpeaker> speakers,
    List<VoiceClipLabel> labels,
    Map<String, String> speakerNames,
    @Nullable String uploaderKeyName,
    @Nullable String requesterName,
    List<MediaAccessEntry> access
) {
    public String targetName() {
        String name = speakerNames.get(clip.targetUuid());
        if (name != null) {
            return name;
        }
        return clip.targetName() != null ? clip.targetName() : clip.targetUuid();
    }
}
