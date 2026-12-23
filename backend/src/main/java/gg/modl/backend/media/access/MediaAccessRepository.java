package gg.modl.backend.media.access;

import gg.modl.backend.media.MediaKind;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface MediaAccessRepository {
    void insert(MediaAccessEntry entry);

    List<MediaAccessEntry> list(MediaKind kind, String mediaId, @Nullable MediaAccessCursor before, int limit);

    long deleteOlderThan(Instant cutoff, int limit);
}
