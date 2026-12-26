package gg.modl.backend.player.dto.response;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record StartupView(
    String panelUrl,
    String timestamp,
    String serverInstanceId,
    @Nullable String serverKeyName,
    boolean realtimeEnabled,
    String realtimeUrl,
    int realtimeProtocolVersion,
    List<String> realtimeTopics,
    boolean networkHub,
    String modlVersion,
    @Nullable String latestVersion,
    @Nullable String latestReleaseUrl
) {
}
