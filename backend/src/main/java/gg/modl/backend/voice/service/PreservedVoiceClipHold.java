package gg.modl.backend.voice.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.hold.MediaHold;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PreservedVoiceClipHold implements MediaHold {
    private final VoiceClipRepository clips;

    @Override
    public Set<String> held(Server server, MediaKind kind, List<String> mediaIds) {
        return kind == MediaKind.VOICE ? clips.findPreservedAmong(mediaIds) : Set.of();
    }
}
