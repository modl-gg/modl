package gg.modl.backend.transcription.job;

import gg.modl.backend.transcription.usage.TranscriptionLane;
import java.time.Instant;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder(toBuilder = true)
public record TranscriptionJob(
    String id,
    String clipId,
    int trackIndex,
    TranscriptionLane lane,
    TranscriptionJobStatus status,
    int attempts,
    @Nullable Instant leaseExpiresAt,
    @Nullable String provider,
    @Nullable String model,
    TranscriptionRequester requestedBy,
    @Nullable String requestedById,
    boolean fullTrack,
    @Nullable String errorCode,
    long submittedMs,
    Instant requestedAt,
    Instant createdAt,
    Instant updatedAt
) {
    public static final int MAX_ATTEMPTS = 3;
    static final String TRANSCRIPTION_OFF = "TRANSCRIPTION_OFF";

    public boolean lastAttempt() {
        return attempts >= MAX_ATTEMPTS;
    }

    public boolean skippedWhileOff() {
        return status == TranscriptionJobStatus.SKIPPED && TRANSCRIPTION_OFF.equals(errorCode);
    }
}
