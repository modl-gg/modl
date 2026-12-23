package gg.modl.backend.replay.repository;

import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.media.upload.MediaUploadClaim;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReplayRepository {
    void insert(ReplayDocument replay);

    boolean claimUpload(MediaUploadClaim claim, Instant now);

    boolean holdClaim(MediaUploadClaim claim);

    boolean completeUpload(MediaUploadClaim claim, long fileSize, int formatVersion);

    boolean failUpload(MediaUploadClaim claim);

    boolean releaseUpload(MediaUploadClaim claim);

    Optional<ReplayDocument> findById(String replayId);

    List<ReplayDocument> findByIds(Collection<String> replayIds);

    boolean labelIfUnlabeled(String replayId, List<ReplayLabel> labels);

    List<ReplayDocument> findByTargetUuid(String targetUuid, int limit);

    List<ReplayDocument> findExpiredWithStorageKey(Instant cutoff, @Nullable ReplayCursor after, int limit);

    List<ReplayDocument> findExpiredWithMissingStorageKey(Instant cutoff, @Nullable ReplayCursor after, int limit);

    List<ReplayDocument> findAbandonedUploads(Instant cutoff, @Nullable ReplayCursor after, int limit);

    List<ReplayDocument> findByStorageKeys(Collection<String> storageKeys);

    List<ReplayDocument> lockForDeletion(Collection<String> replayIds);

    void lockForShare(String replayId);

    long deleteByIds(Collection<String> replayIds);
}
