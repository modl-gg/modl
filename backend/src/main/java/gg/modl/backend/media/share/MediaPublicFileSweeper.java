package gg.modl.backend.media.share;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.retention.DrainedPage;
import gg.modl.backend.retention.CursorDrain;
import gg.modl.backend.retention.TimedDrain;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaPublicFileSweeper implements RetentionTask {
    static final int PAGE_SIZE = 200;

    private final MediaShareService shares;
    private final TimedDrain retentionDrain;
    private final Map<MediaKind, CursorDrain<String>> released = new ConcurrentHashMap<>();

    @Override
    public String subject() {
        return "shared media files";
    }

    @Override
    public long purge(Server server, Instant now) {
        return shares.kindsWithPublicFiles().stream().mapToLong(kind -> release(server, kind)).sum();
    }

    private long release(Server server, MediaKind kind) {
        return released.computeIfAbsent(kind, unused -> retentionDrain.byCursor()).run((after, limit) -> {
            int size = Math.min(limit, PAGE_SIZE);
            List<String> page = shares.mediaWithPublicFiles(kind, after, size);
            return DrainedPage.of(page, size, Function.identity(), shares.releaseExpiredPublicFiles(server, kind, page));
        });
    }
}
