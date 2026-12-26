package gg.modl.backend.storage.service;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UnattachedUploadRetentionTask implements RetentionTask {
    private final StorageDeletionService storageDeletionService;
    private final RestoredDatabaseMarker restoredDatabase;
    private final TimedDrain retentionDrain;

    @Override
    public String subject() {
        return "uploads never submitted";
    }

    @Override
    public long purge(Server server, Instant now) {
        Instant uploadedSince = restoredDatabase.protectedBefore(now);
        return retentionDrain.drain(limit -> storageDeletionService.deleteUnattachedExpired(server, now, uploadedSince, limit));
    }
}
