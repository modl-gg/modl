package gg.modl.backend.replay.repository;

import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface ReplayRepository {
    void insert(ReplayDocument replay);

    boolean claimUpload(MediaUploadClaim claim, Instant now);

    boolean holdClaim(MediaUploadClaim claim);

    boolean completeUpload(MediaUploadClaim claim, UploadedFile file, int formatVersion);

    boolean failUpload(MediaUploadClaim claim);

    boolean releaseUpload(MediaUploadClaim claim);

    Optional<ReplayDocument> findById(String replayId);

    List<ReplayDocument> findByIds(Collection<String> replayIds);

    boolean saveLabels(String replayId, List<ReplayLabel> labels);

    List<ReplayDocument> findByTargetUuid(String targetUuid, int limit);

    List<ReplayDocument> findUnusable(Instant cutoff, @Nullable MediaCursor after, int limit);

    List<ReplayDocument> findCompletedBefore(Instant cutoff, @Nullable MediaCursor after, int limit);

    List<ReplayDocument> findByStorageKeys(Collection<String> storageKeys);

    List<ReplayDocument> lockForDeletion(Collection<String> replayIds);

    void lockForShare(String replayId);

    boolean setShareStorageKey(String replayId, @Nullable String replacedKey, String storageKey);

    Optional<String> clearShareStorageKey(String replayId);

    List<String> findIdsWithShareFile(@Nullable String afterId, int limit);

    long deleteByIds(Collection<String> replayIds);
}
