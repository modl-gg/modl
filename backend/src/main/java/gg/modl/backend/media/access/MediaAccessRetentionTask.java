package gg.modl.backend.media.access;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaAccessRetentionTask implements RetentionTask {
    static final int BATCH = 500;

    private final DataRetentionSettingsService retentionSettings;
    private final MediaAccessRepository repository;
    private final UnitOfWork unitOfWork;

    @Override
    public String subject() {
        return "media access log";
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant cutoff = now.minus(Duration.ofDays(retentionSettings.getDataRetentionSettings(server).getAuditLogDays()));
        long total = 0L;
        long removed;
        do {
            removed = unitOfWork.write(() -> repository.deleteOlderThan(cutoff, BATCH));
            total += removed;
        } while (removed == BATCH);
        return total;
    }
}
