package gg.modl.backend.voice.repository;

import gg.modl.backend.media.upload.MediaUploadClaim;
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

    boolean completeUpload(MediaUploadClaim claim, long fileSize, ValidatedVoiceClip validated);

    boolean failUpload(MediaUploadClaim claim);

    boolean releaseUpload(MediaUploadClaim claim);

    List<VoiceClipSpeaker> speakers(String clipId);

    Map<String, List<VoiceClipSpeaker>> speakersOf(Collection<String> clipIds);

    List<VoiceClip> findByTargetUuid(String targetUuid, int limit);

    List<String> findIdsInvolving(String playerUuid, int limit);

    List<VoiceClip> findSettledBefore(Instant cutoff, @Nullable VoiceClipCursor after, int limit);

    List<VoiceClip> findAbandonedUploads(Instant cutoff, @Nullable VoiceClipCursor after, int limit);

    List<VoiceClip> findOldestComplete(@Nullable VoiceClipCursor after, int limit);

    Set<String> findPreservedAmong(Collection<String> clipIds);

    List<VoiceClip> lockForDeletion(Collection<String> clipIds);

    long deleteByIds(Collection<String> clipIds);

    List<String> findIdsByStorageKeys(Collection<String> storageKeys);

    boolean setPreserved(String clipId, @Nullable String preservedBy, @Nullable String reason, @Nullable Instant preservedAt);

    boolean swapToMinimized(String clipId, String expectedStorageKey, String storageKey, long fileSize, String sha256,
                            int durationMs, VoiceClipSpeaker target, Instant minimizedAt);
}
