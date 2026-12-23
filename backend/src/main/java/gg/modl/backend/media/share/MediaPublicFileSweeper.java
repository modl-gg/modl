package gg.modl.backend.media.share;

import gg.modl.backend.infrastructure.scheduling.KeysetDrainer;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaPublicFileSweeper implements RetentionTask {
    static final int PAGE_SIZE = 200;
    private static final int UNTIL_EXHAUSTED = Integer.MAX_VALUE;

    private final MediaShareService shares;

    @Override
    public String subject() {
        return "shared media files";
    }

    @Override
    public long purge(Server server, Instant now) {
        long released = 0L;
        for (MediaKind kind : shares.kindsWithPublicFiles()) {
            released += KeysetDrainer.<String, String>drain(UNTIL_EXHAUSTED, PAGE_SIZE,
                (after, limit) -> shares.mediaWithPublicFiles(kind, after, limit),
                List::getLast,
                page -> shares.releaseExpiredPublicFiles(server, kind, page));
        }
        return released;
    }
}
