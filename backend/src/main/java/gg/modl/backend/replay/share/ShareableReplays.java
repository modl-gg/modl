package gg.modl.backend.replay.share;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.PublicMediaFiles;
import gg.modl.backend.media.share.ShareableMedia;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.ObjectStorage;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ShareableReplays implements ShareableMedia {
    static final String SHARE_FILE_NAME = "shared.modlreplay";
    private static final String UPLOAD_EXPIRED = "REPLAY_UPLOAD_EXPIRED";
    private static final String UNKNOWN_TARGET = "an unknown player";

    private final ReplayRepository replays;
    private final ObjectStorage objectStorage;
    private final ReplayPublicFiles replayFiles;
    private final PublicMediaFiles publicFiles;
    private final PublicUrls publicUrls;

    @Override
    public MediaKind kind() {
        return MediaKind.REPLAY;
    }

    @Override
    public Optional<ShareSubject> shareable(String mediaId) {
        return completed(mediaId).map(replay -> new ShareSubject(replay.getId(), "the replay of " + targetOf(replay)));
    }

    @Override
    public Set<MediaShareExpiry> expiries() {
        return EnumSet.allOf(MediaShareExpiry.class);
    }

    @Override
    public String publicUrl(String token) {
        return publicUrls.sharedReplay(token);
    }

    @Override
    public void lockForShare(String mediaId) {
        replays.lockForShare(mediaId);
    }

    @Override
    public PublicFile preparePublicFile(Server server, ShareSubject subject) {
        ReplayDocument replay = completed(subject.mediaId()).orElseThrow(ReplayShareService::replayNotFound);
        String existing = replay.getShareStorageKey();
        if (existing != null && objectStorage.stat(existing).isPresent()) {
            return PublicFile.existing(existing);
        }
        return publicFiles.write(MediaCategory.REPLAY, SHARE_FILE_NAME, ReplayService.CONTENT_TYPE, replayFiles.publicCopy(replay),
            existing);
    }

    @Override
    public PublicFileState adoptPublicFile(Server server, String mediaId, PublicFile file) {
        if (!file.written()) {
            String current = replays.findById(mediaId).map(ReplayDocument::getShareStorageKey).orElse(null);
            return current == null ? PublicFileState.MISSING : PublicFileState.IN_PLACE;
        }
        if (!replays.setShareStorageKey(mediaId, file.replacedKey(), file.storageKey())) {
            return PublicFileState.SUPERSEDED;
        }
        if (!publicFiles.record(server, file, ReplayService.CONTENT_TYPE)) {
            throw new ConflictException("The shared replay took too long to store, try again", UPLOAD_EXPIRED);
        }
        return PublicFileState.IN_PLACE;
    }

    @Override
    public Optional<String> releasePublicFile(String mediaId) {
        return replays.clearShareStorageKey(mediaId);
    }

    @Override
    public List<String> mediaWithPublicFiles(@Nullable String afterId, int limit) {
        return replays.findIdsWithShareFile(afterId, limit);
    }

    private Optional<ReplayDocument> completed(String replayId) {
        if (!TextLimits.canMatch(REPLAYS.ID, replayId)) {
            return Optional.empty();
        }
        return replays.findById(replayId).filter(replay -> replay.completedStorageKey().isPresent());
    }

    private static String targetOf(ReplayDocument replay) {
        String name = replay.getTargetName();
        return name == null || name.isBlank() ? UNKNOWN_TARGET : name;
    }
}
