package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.DataRetentionSettingsService;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipCursor;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceRetentionTask implements RetentionTask {
    static final int PAGE_SIZE = 200;
    static final Duration ABANDONED_UPLOAD_AGE = Duration.ofDays(1);
    private static final int UNTIL_EXHAUSTED = Integer.MAX_VALUE;

    private final DataRetentionSettingsService retentionSettings;
    private final VoiceClipRepository clips;
    private final MediaDeletionService deletion;
    private final HeldClipMinimizer minimizer;

    @Override
    public String subject() {
        return "voice clips";
    }

    @Override
    public long purge(Server server, Instant now) {
        long abandoned = KeysetDrainer.drain(UNTIL_EXHAUSTED, PAGE_SIZE,
            (cursor, limit) -> clips.findAbandonedUploads(now.minus(ABANDONED_UPLOAD_AGE), cursor, limit),
            VoiceRetentionTask::cursorAfter,
            page -> deletion.delete(server, MediaKind.VOICE, ids(page)));
        Instant cutoff = now.minus(Duration.ofDays(retentionSettings.getDataRetentionSettings(server).getVoiceClipDays()));
        long expired = KeysetDrainer.drain(UNTIL_EXHAUSTED, PAGE_SIZE,
            (cursor, limit) -> clips.findSettledBefore(cutoff, cursor, limit),
            VoiceRetentionTask::cursorAfter,
            page -> expire(server, page));
        return abandoned + expired;
    }

    private long expire(Server server, List<VoiceClip> page) {
        List<VoiceClip> complete = page.stream().filter(VoiceClip::isComplete).toList();
        List<String> unusable = page.stream().filter(clip -> !clip.isComplete()).map(VoiceClip::id).toList();
        long removed = unusable.isEmpty() ? 0 : deletion.delete(server, MediaKind.VOICE, unusable);
        Set<String> held = deletion.heldAmong(server, MediaKind.VOICE, ids(complete));
        removed += deletion.deleteUnheld(server, MediaKind.VOICE, complete.stream()
            .map(VoiceClip::id).filter(id -> !held.contains(id)).toList());
        complete.stream().filter(clip -> held.contains(clip.id())).forEach(clip -> minimizer.minimize(server, clip));
        return removed;
    }

    private static List<String> ids(List<VoiceClip> page) {
        return page.stream().map(VoiceClip::id).toList();
    }

    private static VoiceClipCursor cursorAfter(List<VoiceClip> page) {
        VoiceClip last = page.getLast();
        return new VoiceClipCursor(last.createdAt(), last.id());
    }
}
