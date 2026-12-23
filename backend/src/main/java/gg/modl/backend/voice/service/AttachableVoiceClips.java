package gg.modl.backend.voice.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AttachableVoiceClips implements AttachableMedia {
    private final VoiceClipRepository clips;

    @Override
    public MediaKind kind() {
        return MediaKind.VOICE;
    }

    @Override
    public Optional<AttachCandidate> find(String mediaId) {
        return clips.findById(mediaId).map(clip -> new AttachCandidate(clip.id(), clip.status(), clip.targetUuid(),
            new AttachCandidate.Captured(clip.uploaderKeyId(), clip.captureRequestId())));
    }
}
