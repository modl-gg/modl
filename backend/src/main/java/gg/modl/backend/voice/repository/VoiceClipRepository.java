package gg.modl.backend.voice.repository;

import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.upload.MediaUploadClaim;
import gg.modl.backend.media.upload.UploadedFile;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface VoiceClipRepository {
    void insert(VoiceClip clip);

    Optional<VoiceClip> findById(String clipId);

    List<VoiceClip> findByIds(Collection<String> clipIds);

    boolean claimUpload(MediaUploadClaim claim, Instant now);

    boolean holdClaim(MediaUploadClaim claim);

    boolean completeUpload(MediaUploadClaim claim, UploadedFile file, ValidatedVoiceClip validated);

    boolean failUpload(MediaUploadClaim claim);

    boolean releaseUpload(MediaUploadClaim claim);

    List<VoiceClipSpeaker> speakers(String clipId);

    Map<String, List<VoiceClipSpeaker>> speakersOf(Collection<String> clipIds);

    List<String> findIdsInvolving(String playerUuid, @Nullable String afterId, int limit);

    List<VoiceClip> findUnusable(Instant cutoff, @Nullable MediaCursor after, int limit);

    List<VoiceClip> findCompletedBefore(Instant cutoff, @Nullable MediaCursor after, int limit);

    List<VoiceClip> findOldestComplete(@Nullable MediaCursor after, int limit);

    Set<String> findPreservedAmong(Collection<String> clipIds);

    Optional<VoiceClip> lockById(String clipId);

    List<VoiceClip> lockForDeletion(Collection<String> clipIds);

    long deleteByIds(Collection<String> clipIds);

    List<String> findIdsByStorageKeys(Collection<String> storageKeys);

    boolean setPreserved(String clipId, @Nullable String preservedBy, @Nullable String reason, @Nullable Instant preservedAt);

    boolean swapArchive(VoiceArchiveSwap swap);

    boolean forgetRequester(String clipId, String requesterUuid);

    void lockForShare(String clipId);

    boolean setShareStorageKey(String clipId, @Nullable String replacedKey, String storageKey);

    Optional<String> clearShareStorageKey(String clipId);

    List<String> findIdsWithShareFile(@Nullable String afterId, int limit);
}
