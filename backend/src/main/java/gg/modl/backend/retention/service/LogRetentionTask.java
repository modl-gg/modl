package gg.modl.backend.retention.service;

import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.repository.AgeRetainedRecords;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DataRetentionSettings;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.function.ToIntFunction;

public final class LogRetentionTask implements RetentionTask {
    private final String subject;
    private final AgeRetainedRecords records;
    private final ToIntFunction<DataRetentionSettings> retentionDays;
    private final DataRetentionSettingsService settingsService;
    private final TimedDrain drain;

    public LogRetentionTask(
        String subject,
        AgeRetainedRecords records,
        ToIntFunction<DataRetentionSettings> retentionDays,
        DataRetentionSettingsService settingsService,
        TimedDrain drain
    ) {
        this.subject = subject;
        this.records = records;
        this.retentionDays = retentionDays;
        this.settingsService = settingsService;
        this.drain = drain;
    }

    @Override
    public String subject() {
        return subject;
    }

    @Override
    public long purge(Server server, Instant now) {
        int days = retentionDays.applyAsInt(settingsService.getDataRetentionSettings(server));
        Instant cutoff = now.minus(Duration.ofDays(days));
        return drain.drain(limit -> records.deleteOldestBatch(cutoff, limit));
    }
}
