package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.MediaShareService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StoredObject;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceShareService {
    private final MediaShareService mediaShares;
    private final VoiceClipStaffService staffClips;
    private final VoiceClipRepository clips;
    private final ObjectStorage objectStorage;

    public CreatedMediaShare create(Server server, @Nullable String actorEmail, String clipId, MediaShareExpiry expiry) {
        return mediaShares.create(server, actorEmail, MediaKind.VOICE, clipId, expiry, VoiceFailures::clipNotFound);
    }

    public Set<MediaShareExpiry> expiries() {
        return mediaShares.expiries(MediaKind.VOICE);
    }

    public List<MediaShare> list(String clipId) {
        return mediaShares.list(MediaKind.VOICE, clipId, VoiceFailures::clipNotFound);
    }

    public List<MediaShare> revoke(Server server, @Nullable String actorEmail, String clipId, String shareId) {
        return mediaShares.revoke(server, actorEmail, MediaKind.VOICE, clipId, shareId, VoiceFailures::clipNotFound);
    }

    public Optional<SharedVoiceClip> open(String token, String clientNetwork) {
        return mediaShares.open(MediaKind.VOICE, token, clientNetwork)
            .flatMap(share -> clips.findById(share.mediaId()))
            .flatMap(clip -> publicObject(clip).map(object -> new SharedVoiceClip(clip, staffClips.targetNameOf(clip),
                object.size(), RESTMappingV1.PUBLIC_SHARED_VOICE_CLIPS + "/" + token + "/file")));
    }

    public Optional<StoredMediaFile> openFile(String token) {
        return mediaShares.openFile(MediaKind.VOICE, token)
            .flatMap(share -> clips.findById(share.mediaId()))
            .flatMap(this::publicObject)
            .map(object -> new StoredMediaFile(objectStorage, object));
    }

    private Optional<StoredObject> publicObject(VoiceClip clip) {
        return Optional.ofNullable(clip.shareStorageKey()).flatMap(objectStorage::stat);
    }

    public record SharedVoiceClip(VoiceClip clip, String targetName, long fileSize, String fileUrl) {
    }
}
