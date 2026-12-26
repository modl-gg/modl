package gg.modl.backend.media.retention;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface ExpiringMedia<M> {
    MediaKind kind();

    List<M> unusable(Instant cutoff, @Nullable MediaCursor after, int limit);

    List<M> completed(Instant cutoff, @Nullable MediaCursor after, int limit);

    MediaCursor cursorOf(M media);

    default void retained(Server server, List<M> held) {
    }
}
