package gg.modl.backend.replay.dto;

import gg.modl.backend.media.MediaStatus;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record PlayerReplayResponse(
    String replayId,
    @Nullable String targetUuid,
    @Nullable String targetName,
    @Nullable String mcVersion,
    long fileSize,
    Instant createdAt,
    MediaStatus status,
    @Nullable String replayUrl
) {}
