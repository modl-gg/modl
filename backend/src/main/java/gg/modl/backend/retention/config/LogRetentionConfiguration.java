package gg.modl.backend.retention.config;

import gg.modl.backend.livemoderation.repository.LiveOutcomeRepository;
import gg.modl.backend.log.repository.AuditLogRepository;
import gg.modl.backend.log.repository.ChatLogRepository;
import gg.modl.backend.log.repository.CommandLogRepository;
import gg.modl.backend.log.repository.VoiceLogRepository;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.FixedAgeRetentionTask;
import gg.modl.backend.retention.service.LogRetentionTask;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class LogRetentionConfiguration {
    private static final Duration LIVE_OUTCOME_RETENTION = Duration.ofDays(365);

    @Bean
    LogRetentionTask chatLogRetention(ChatLogRepository chatLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new LogRetentionTask("chat logs", chatLogs, DataRetentionSettings::getChatLogDays, settingsService,
            retentionDrain);
    }

    @Bean
    LogRetentionTask commandLogRetention(CommandLogRepository commandLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new LogRetentionTask("command logs", commandLogs, DataRetentionSettings::getChatLogDays, settingsService,
            retentionDrain);
    }

    @Bean
    LogRetentionTask auditLogRetention(AuditLogRepository auditLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new LogRetentionTask("audit log entries", auditLogs, DataRetentionSettings::getAuditLogDays, settingsService,
            retentionDrain);
    }

    @Bean
    VoiceLogRetentionDays voiceLogRetentionDays() {
        return settings -> VoiceLogRetentionDays.DEFAULT_DAYS;
    }

    @Bean
    LogRetentionTask voiceLogRetention(VoiceLogRepository voiceLogs, VoiceLogRetentionDays days,
        DataRetentionSettingsService settingsService, TimedDrain retentionDrain) {
        return new LogRetentionTask("voice logs", voiceLogs, days::days, settingsService, retentionDrain);
    }

    @Bean
    FixedAgeRetentionTask liveOutcomeRetention(LiveOutcomeRepository outcomes, TimedDrain retentionDrain) {
        return new FixedAgeRetentionTask("live moderation outcomes", outcomes, LIVE_OUTCOME_RETENTION, retentionDrain);
    }
}
