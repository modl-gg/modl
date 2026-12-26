package gg.modl.backend.replay.dto;

import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayLabel;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record PanelReplayView(
    String replayId,
    @Nullable String mcVersion,
    MediaStatus status,
    long fileSize,
    long createdAt,
    @Nullable String targetUuid,
    @Nullable String targetName,
    List<ReplayLabel> labels,
    @Nullable String replayUrl,
    @Nullable Integer formatVersion
) {}
