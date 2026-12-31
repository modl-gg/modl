package gg.modl.backend.replay.service;

import gg.modl.backend.backup.RestoredDatabaseMarker;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.retention.ExpiringMedia;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.retention.MediaRetentionSweep;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.settings.ReplayRetentionSettings;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReplayRetentionTask implements RetentionTask {
    private final ReplayRetentionSettingsService replayRetentionSettingsService;
    private final ReplayRepository replayRepository;
    private final MediaRetentionSweep sweep;
    private final RestoredDatabaseMarker restoredDatabase;

    @Override
    public String subject() {
        return "replays";
    }

    @Override
    public long purge(Server server, Instant now) {
        ExpiringReplays replays = new ExpiringReplays(replayRepository, new MediaCursor(restoredDatabase.protectedBefore(now), ""));
        long unusable = sweep.removeUnusable(server, replays, now);
        ReplayRetentionSettings settings = replayRetentionSettingsService.getReplayRetentionSettings(server);
        if (!settings.isEnabled()) {
            return unusable;
        }
        return unusable + sweep.removeExpired(server, replays, now.minus(Duration.ofDays(settings.getDays())));
    }

    private record ExpiringReplays(ReplayRepository replays, MediaCursor start) implements ExpiringMedia<ReplayDocument> {
        @Override
        public MediaKind kind() {
            return MediaKind.REPLAY;
        }

        @Override
        public List<ReplayDocument> unusable(Instant cutoff, @Nullable MediaCursor after, int limit) {
            return replays.findUnusable(cutoff, laterOf(after), limit);
        }

        @Override
        public List<ReplayDocument> completed(Instant cutoff, @Nullable MediaCursor after, int limit) {
            return replays.findCompletedBefore(cutoff, laterOf(after), limit);
        }

        @Override
        public MediaCursor cursorOf(ReplayDocument replay) {
            return new MediaCursor(replay.getCreatedAt(), replay.getId());
        }

        private MediaCursor laterOf(@Nullable MediaCursor after) {
            return after == null || after.createdAt().isBefore(start.createdAt()) ? start : after;
        }
    }
}
