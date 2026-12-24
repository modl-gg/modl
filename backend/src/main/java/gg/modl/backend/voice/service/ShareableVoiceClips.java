package gg.modl.backend.voice.service;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.ShareableMedia.PublicFile;
import gg.modl.backend.media.share.ShareableMedia.PublicFileState;
import gg.modl.backend.media.share.ShareableMedia.ShareSubject;
import gg.modl.backend.media.share.ShareableMedia;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.storage.service.UploadConfirmation;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ShareableVoiceClips implements ShareableMedia {
    static final String SHARE_FILE_NAME = "shared.modlvoice";
    private static final String UNKNOWN_TARGET = "an unknown player";

    private final VoiceClipRepository clips;
    private final VoicePlayerNames names;
    private final ObjectStorage objectStorage;
    private final StorageLimitPolicy storageLimitPolicy;
    private final StorageMetadataService storageMetadataService;
    private final PublicUrls publicUrls;

    @Override
    public MediaKind kind() {
        return MediaKind.VOICE;
    }

    @Override
    public Optional<ShareSubject> shareable(String mediaId) {
        return completed(mediaId).map(clip -> new ShareSubject(clip.id(), "the voice clip of " + targetOf(clip)));
    }

    @Override
    public Set<MediaShareExpiry> expiries() {
        return EnumSet.complementOf(EnumSet.of(MediaShareExpiry.NEVER));
    }

    @Override
    public String publicUrl(String token) {
        return publicUrls.sharedVoiceClip(token);
    }

    @Override
    public void lockForShare(String mediaId) {
        clips.lockForShare(mediaId);
    }

    @Override
    public Optional<PublicFile> preparePublicFile(Server server, ShareSubject subject) {
        VoiceClip clip = completed(subject.mediaId()).orElseThrow(VoiceFailures::clipNotFound);
        String existing = clip.shareStorageKey();
        if (existing != null && objectStorage.stat(existing).isPresent()) {
            return Optional.of(PublicFile.existing(existing));
        }
        String sourceKey = clip.completedStorageKey().orElseThrow(VoiceFailures::clipNotFound);
        byte[] archive = publicArchive(sourceKey, clip.fileSize());
        String publicKey = StorageKeyUtils.buildKey(MediaCategory.VOICE, SHARE_FILE_NAME, null);
        storageLimitPolicy.reserve(publicKey, archive.length, storageLimitPolicy.uploadDeadline());
        try {
            objectStorage.write(publicKey, new ByteArrayInputStream(archive), archive.length, VoiceClipService.CONTENT_TYPE);
        } catch (RuntimeException e) {
            storageLimitPolicy.cancel(publicKey);
            throw e;
        }
        UploadConfirmation confirmation =
            storageMetadataService.confirmUpload(server, publicKey, archive.length, VoiceClipService.CONTENT_TYPE);
        if (!confirmation.recorded()) {
            objectStorage.delete(publicKey);
            throw VoiceFailures.uploadExpired();
        }
        return Optional.of(PublicFile.written(publicKey, existing));
    }

    @Override
    public PublicFileState adoptPublicFile(String mediaId, PublicFile file) {
        if (file.written()) {
            return clips.setShareStorageKey(mediaId, file.replacedKey(), file.storageKey())
                ? PublicFileState.IN_PLACE : PublicFileState.SUPERSEDED;
        }
        String current = clips.findById(mediaId).map(VoiceClip::shareStorageKey).orElse(null);
        return current == null ? PublicFileState.MISSING : PublicFileState.IN_PLACE;
    }

    @Override
    public Optional<String> releasePublicFile(String mediaId) {
        return clips.clearShareStorageKey(mediaId);
    }

    @Override
    public List<String> mediaWithPublicFiles(@Nullable String afterId, int limit) {
        return clips.findIdsWithShareFile(afterId, limit);
    }

    private String targetOf(VoiceClip clip) {
        String stored = clip.targetName();
        return stored != null ? stored : names.nameOf(clip.targetUuid(), UNKNOWN_TARGET);
    }

    private byte[] publicArchive(String sourceKey, long size) {
        try (InputStream source = objectStorage.read(sourceKey)) {
            byte[] data = VoiceArchives.readBounded(source, size).orElseThrow(VoiceFailures::fileInvalid);
            return VoiceArchives.publicShare(data).archive();
        } catch (IOException e) {
            throw new UncheckedIOException("The voice clip could not be read", e);
        }
    }

    private Optional<VoiceClip> completed(String clipId) {
        if (!TextLimits.canMatch(VOICE_CLIPS.ID, clipId)) {
            return Optional.empty();
        }
        return clips.findById(clipId).filter(clip -> clip.completedStorageKey().isPresent());
    }
}
