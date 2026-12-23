package gg.modl.backend.replay.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayCursor;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.ReplayRetentionSettings;
import gg.modl.backend.settings.service.ReplayRetentionSettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReplayRetentionTask implements RetentionTask {
    static final int PAGE_SIZE = 200;
    static final Duration ABANDONED_UPLOAD_AGE = Duration.ofDays(1);
    private static final int UNTIL_EXHAUSTED = Integer.MAX_VALUE;

    private final ReplayRetentionSettingsService replayRetentionSettingsService;
    private final ReplayRepository replayRepository;
    private final MediaDeletionService mediaDeletionService;

    @Override
    public String subject() {
        return "replays";
    }

    @Override
    public long purge(Server server, Instant now) {
        long abandoned = drain(server, now.minus(ABANDONED_UPLOAD_AGE), replayRepository::findAbandonedUploads);
        ReplayRetentionSettings settings = replayRetentionSettingsService.getReplayRetentionSettings(server);
        if (!settings.isEnabled()) {
            return abandoned;
        }
        Instant cutoff = now.minus(Duration.ofDays(settings.getDays()));
        return abandoned
            + drain(server, cutoff, replayRepository::findExpiredWithStorageKey)
            + drain(server, cutoff, replayRepository::findExpiredWithMissingStorageKey);
    }

    private long drain(Server server, Instant cutoff, ExpiredReplayFinder finder) {
        return KeysetDrainer.drain(UNTIL_EXHAUSTED, PAGE_SIZE,
            (cursor, limit) -> finder.find(cutoff, cursor, limit),
            ReplayRetentionTask::cursorAfter,
            page -> mediaDeletionService.deleteUnheld(server, MediaKind.REPLAY,
                page.stream().map(ReplayDocument::getId).filter(Objects::nonNull).toList()));
    }

    private static ReplayCursor cursorAfter(List<ReplayDocument> page) {
        ReplayDocument last = page.getLast();
        return new ReplayCursor(last.getCreatedAt(), last.getId());
    }

    @FunctionalInterface
    private interface ExpiredReplayFinder {
        List<ReplayDocument> find(Instant cutoff, @Nullable ReplayCursor after, int limit);
    }
}
