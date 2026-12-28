package gg.modl.backend.voice.data;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.capture.CaptureRequesterKind;
import gg.modl.backend.media.upload.PendingUpload;
import gg.modl.backend.serverkey.ServerKeyScope;
import java.time.Instant;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder(toBuilder = true)
public record VoiceClip(
    String id,
    String targetUuid,
    @Nullable String targetName,
    String serverName,
    @Nullable String mcVersion,
    long fileSize,
    int durationMs,
    int trackCount,
    @Nullable String storageKey,
    MediaStatus status,
    @Nullable Integer formatVersion,
    @Nullable String sha256,
    @Nullable String uploaderKeyId,
    ServerKeyScope uploaderScope,
    @Nullable String captureRequestId,
    VoiceClipReason reason,
    CaptureRequesterKind requesterKind,
    @Nullable String requesterId,
    VoicePluginName voicePlugin,
    @Nullable String voicePluginVersion,
    @Nullable String preservedBy,
    @Nullable String preservedReason,
    @Nullable Instant preservedAt,
    @Nullable Instant minimizedAt,
    @Nullable String shareStorageKey,
    Instant createdAt,
    @Nullable Instant recordedStart
) implements PendingUpload {

    @Override
    public String mediaId() {
        return id;
    }

    public Optional<String> completedStorageKey() {
        return status == MediaStatus.COMPLETE ? Optional.ofNullable(storageKey) : Optional.empty();
    }

    public String revision() {
        return sha256 == null ? "" : sha256;
    }

    public boolean hasRevision(String expected) {
        return revision().equals(expected);
    }

    public Instant startedAt() {
        return recordedStart != null ? recordedStart : latestStart(durationMs);
    }

    public Instant latestStart(int clipDurationMs) {
        return createdAt.minusMillis(clipDurationMs);
    }

    public boolean isComplete() {
        return status == MediaStatus.COMPLETE;
    }

    public boolean preserved() {
        return preservedAt != null;
    }

    public boolean minimized() {
        return minimizedAt != null;
    }
}
