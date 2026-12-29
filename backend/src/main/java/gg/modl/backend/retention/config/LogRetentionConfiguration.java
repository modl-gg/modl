package gg.modl.backend.retention.config;

import gg.modl.backend.livemoderation.repository.LiveOutcomeRepository;
import gg.modl.backend.log.repository.AuditLogRepository;
import gg.modl.backend.log.repository.ChatLogRepository;
import gg.modl.backend.log.repository.CommandLogRepository;
import gg.modl.backend.log.repository.VoiceLogRepository;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.AgeRetentionTask;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.ExpiredTicketDrafts;
import java.time.Duration;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class LogRetentionConfiguration {
    private static final Duration LIVE_OUTCOME_RETENTION = Duration.ofDays(365);
    private static final Duration TICKET_DRAFT_RETENTION = Duration.ofDays(30);

    @Bean
    AgeRetentionTask chatLogRetention(ChatLogRepository chatLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new AgeRetentionTask("chat logs", chatLogs, chosenDays(settingsService, DataRetentionSettings::getChatLogDays),
            retentionDrain);
    }

    @Bean
    AgeRetentionTask commandLogRetention(CommandLogRepository commandLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new AgeRetentionTask("command logs", commandLogs, chosenDays(settingsService, DataRetentionSettings::getChatLogDays),
            retentionDrain);
    }

    @Bean
    AgeRetentionTask auditLogRetention(AuditLogRepository auditLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new AgeRetentionTask("audit log entries", auditLogs, chosenDays(settingsService, DataRetentionSettings::getAuditLogDays),
            retentionDrain);
    }

    @Bean
    AgeRetentionTask voiceLogRetention(VoiceLogRepository voiceLogs, DataRetentionSettingsService settingsService,
        TimedDrain retentionDrain) {
        return new AgeRetentionTask("voice logs", voiceLogs, chosenDays(settingsService, DataRetentionSettings::getVoiceLogDays),
            retentionDrain);
    }

    @Bean
    AgeRetentionTask liveOutcomeRetention(LiveOutcomeRepository outcomes, TimedDrain retentionDrain) {
        return new AgeRetentionTask("live moderation outcomes", outcomes, server -> LIVE_OUTCOME_RETENTION, retentionDrain);
    }

    @Bean
    AgeRetentionTask ticketDraftRetention(ExpiredTicketDrafts drafts, TimedDrain retentionDrain) {
        return new AgeRetentionTask("unfinished tickets", drafts, server -> TICKET_DRAFT_RETENTION, retentionDrain);
    }

    private static Function<Server, Duration> chosenDays(DataRetentionSettingsService settingsService,
        ToIntFunction<DataRetentionSettings> days) {
        return server -> Duration.ofDays(days.applyAsInt(settingsService.getDataRetentionSettings(server)));
    }
}
