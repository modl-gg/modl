package gg.modl.backend.storage.service;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.media.retention.DrainedPage;
import gg.modl.backend.retention.CursorDrain;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.repository.AttachedFile;
import gg.modl.backend.storage.repository.AttachedFileRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.util.function.SingletonSupplier;

@Component
public class AttachedFileRetentionTask implements RetentionTask {
    static final int PAGE_SIZE = 200;

    private final DataRetentionSettingsService dataRetentionSettingsService;
    private final AttachedFileRepository attachedFiles;
    private final StorageDeletionService storageDeletionService;
    private final RestoredDatabaseMarker restoredDatabase;
    private final UnitOfWork unitOfWork;
    private final CursorDrain<AttachedFile> drain;

    public AttachedFileRetentionTask(DataRetentionSettingsService dataRetentionSettingsService, AttachedFileRepository attachedFiles,
                                     StorageDeletionService storageDeletionService, RestoredDatabaseMarker restoredDatabase,
                                     UnitOfWork unitOfWork, TimedDrain retentionDrain) {
        this.dataRetentionSettingsService = dataRetentionSettingsService;
        this.attachedFiles = attachedFiles;
        this.storageDeletionService = storageDeletionService;
        this.restoredDatabase = restoredDatabase;
        this.unitOfWork = unitOfWork;
        this.drain = retentionDrain.byCursor();
    }

    @Override
    public String subject() {
        return "ticket, appeal, and evidence files";
    }

    @Override
    public long purge(Server server, Instant now) {
        DataRetentionSettings settings = dataRetentionSettingsService.getDataRetentionSettings(server);
        if (!settings.isAttachedFilesExpire()) {
            return 0L;
        }
        Instant cutoff = now.minus(Duration.ofDays(settings.getAttachedFileDays()));
        Instant storedSince = restoredDatabase.protectedBefore(now);
        if (!storedSince.isBefore(cutoff)) {
            return 0L;
        }
        Supplier<Set<String>> keptForever = SingletonSupplier.of(() -> unitOfWork.read(attachedFiles::findKeptForever));
        return drain.run((after, limit) -> {
            int size = Math.min(limit, PAGE_SIZE);
            List<AttachedFile> page = unitOfWork.read(() -> attachedFiles.findStoredBetween(storedSince, cutoff, after, size));
            List<String> unneeded = unitOfWork.read(() ->
                unneededAmong(page.stream().map(AttachedFile::key).toList(), keptForever, cutoff, now));
            return DrainedPage.of(page, size, Function.identity(), deleteStillUnneeded(server, unneeded, cutoff, now));
        });
    }

    private long deleteStillUnneeded(Server server, List<String> candidates, Instant cutoff, Instant now) {
        if (candidates.isEmpty()) {
            return 0L;
        }
        return unitOfWork.write(() -> {
            List<String> locked = attachedFiles.lockForDeletion(candidates);
            List<String> unneeded = unneededAmong(locked, attachedFiles::findKeptForever, cutoff, now);
            storageDeletionService.deleteWithUnit(server, unneeded);
            return (long) unneeded.size();
        });
    }

    private List<String> unneededAmong(List<String> keys, Supplier<Set<String>> keptForever, Instant cutoff, Instant now) {
        Set<String> needed = attachedFiles.findNeededSince(keys, cutoff, now);
        List<String> ended = keys.stream().filter(key -> !needed.contains(key)).toList();
        if (ended.isEmpty()) {
            return ended;
        }
        Set<String> kept = keptForever.get();
        return ended.stream().filter(key -> !kept.contains(key)).toList();
    }
}
