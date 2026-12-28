package gg.modl.backend.media.retention;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.deletion.MediaDeletionService;
import gg.modl.backend.retention.CursorDrain;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.server.data.Server;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaRetentionSweep {
    public static final int PAGE_SIZE = 200;
    public static final Duration UNUSABLE_AGE = Duration.ofDays(1);

    private final MediaDeletionService deletion;
    private final TimedDrain retentionDrain;
    private final Map<MediaKind, CursorDrain<MediaCursor>> unusable = new ConcurrentHashMap<>();
    private final Map<MediaKind, CursorDrain<MediaCursor>> expired = new ConcurrentHashMap<>();

    public <M> long removeUnusable(Server server, ExpiringMedia<M> media, Instant now) {
        Instant cutoff = now.minus(UNUSABLE_AGE);
        return unusable.computeIfAbsent(media.kind(), kind -> retentionDrain.byCursor()).run((after, limit) -> {
            int size = Math.min(limit, PAGE_SIZE);
            List<M> page = media.unusable(cutoff, after, size);
            return DrainedPage.of(page, size, media::cursorOf, deletion.delete(server, media.kind(), idsOf(media, page)));
        });
    }

    public <M> long removeExpired(Server server, ExpiringMedia<M> media, Instant cutoff) {
        return expired.computeIfAbsent(media.kind(), kind -> retentionDrain.byCursor()).run((after, limit) -> {
            int size = Math.min(limit, PAGE_SIZE);
            List<M> page = media.completed(cutoff, after, size);
            return DrainedPage.of(page, size, media::cursorOf, removeUnheld(server, media, page));
        });
    }

    private <M> long removeUnheld(Server server, ExpiringMedia<M> media, List<M> page) {
        List<String> ids = idsOf(media, page);
        long removed = deletion.deleteUnheld(server, media.kind(), ids);
        if (removed < page.size()) {
            Set<String> held = deletion.heldAmong(server, media.kind(), ids);
            media.retained(server, page.stream().filter(kept -> held.contains(media.cursorOf(kept).id())).toList());
        }
        return removed;
    }

    private static <M> List<String> idsOf(ExpiringMedia<M> media, List<M> page) {
        return page.stream().map(kept -> media.cursorOf(kept).id()).toList();
    }
}
