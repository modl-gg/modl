package gg.modl.backend.voice.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaRecordStore;
import gg.modl.backend.media.deletion.StoredMedia;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class VoiceRecords implements MediaRecordStore {
    private final VoiceClipRepository clips;

    @Override
    public MediaKind kind() {
        return MediaKind.VOICE;
    }

    @Override
    public MediaCategory category() {
        return MediaCategory.VOICE;
    }

    @Override
    public List<StoredMedia> lockForDeletion(Collection<String> mediaIds) {
        return clips.lockForDeletion(mediaIds).stream().map(clip -> StoredMedia.of(clip.id(), clip.storageKey(), clip.shareStorageKey())).toList();
    }

    @Override
    public long deleteByIds(Collection<String> mediaIds) {
        return clips.deleteByIds(mediaIds);
    }

    @Override
    public List<String> idsByStorageKeys(Collection<String> storageKeys) {
        return clips.findIdsByStorageKeys(storageKeys);
    }
}
