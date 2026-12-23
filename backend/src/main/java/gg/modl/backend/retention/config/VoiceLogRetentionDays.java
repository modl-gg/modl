package gg.modl.backend.retention.config;

import gg.modl.backend.settings.data.DataRetentionSettings;

@FunctionalInterface
public interface VoiceLogRetentionDays {
    int DEFAULT_DAYS = 7;

    int days(DataRetentionSettings settings);
}
