package gg.modl.backend.voice.service;

import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoicePluginName;
import org.jspecify.annotations.Nullable;

public record VoiceClipUpload(
    String targetUuid,
    long sizeBytes,
    int durationMs,
    int trackCount,
    @Nullable String mcVersion,
    @Nullable String serverName,
    @Nullable String captureRequestId,
    VoiceClipReason reason,
    VoicePluginName voicePlugin,
    @Nullable String voicePluginVersion
) {
}
