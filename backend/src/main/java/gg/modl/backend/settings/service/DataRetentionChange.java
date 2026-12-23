package gg.modl.backend.settings.service;

import org.jspecify.annotations.Nullable;

public record DataRetentionChange(
    @Nullable Integer chatLogDays,
    @Nullable Integer auditLogDays,
    @Nullable Integer voiceClipDays,
    @Nullable Integer voiceLogDays
) {
}
