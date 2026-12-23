package gg.modl.backend.media.attach;

import gg.modl.backend.media.MediaStatus;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record AttachCandidate(String mediaId, MediaStatus status, @Nullable String targetUuid, Provenance provenance,
                              Summary summary) {

    public sealed interface Provenance {
    }

    public record Unrecorded() implements Provenance {
    }

    public record Captured(@Nullable String uploaderKeyId, @Nullable String captureRequestId) implements Provenance {
    }

    public record Summary(@Nullable String targetName, int durationMs, int trackCount, Instant capturedAt) {
    }
}
