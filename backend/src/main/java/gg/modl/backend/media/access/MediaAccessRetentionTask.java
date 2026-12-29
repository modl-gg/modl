package gg.modl.backend.media.access;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaAccessRetentionTask implements RetentionTask {
    private final DataRetentionSettingsService retentionSettings;
    private final MediaAccessRepository repository;
    private final UnitOfWork unitOfWork;
    private final TimedDrain retentionDrain;

    @Override
    public String subject() {
        return "media access log";
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = now.minus(Duration.ofDays(retentionSettings.getDataRetentionSettings(server).getAuditLogDays()));
        return retentionDrain.drain(limit -> unitOfWork.write(() -> repository.deleteOlderThan(cutoff, limit)));
    }
}
