package gg.modl.backend.retention.settings;

import org.jspecify.annotations.Nullable;

public record DataRetentionChange(
    @Nullable Integer chatLogDays,
    @Nullable Integer auditLogDays,
    @Nullable Integer voiceClipDays,
    @Nullable Integer voiceLogDays,
    @Nullable Boolean attachedFilesExpire,
    @Nullable Integer attachedFileDays
) {
}
