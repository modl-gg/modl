package gg.modl.backend.voice.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.Collection;
import java.util.List;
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
        return clips.findById(mediaId).map(AttachableVoiceClips::candidateOf);
    }

    @Override
    public List<AttachCandidate> findAll(Collection<String> mediaIds) {
        return clips.findByIds(mediaIds).stream().map(AttachableVoiceClips::candidateOf).toList();
    }

    private static AttachCandidate candidateOf(VoiceClip clip) {
        return new AttachCandidate(clip.id(), clip.status(), clip.targetUuid(),
            new AttachCandidate.Captured(clip.uploaderKeyId(), clip.captureRequestId()),
            new AttachCandidate.Summary(clip.targetName(), clip.durationMs(), clip.trackCount(), clip.createdAt()));
    }
}
