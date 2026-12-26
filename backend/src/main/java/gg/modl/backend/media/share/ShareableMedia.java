package gg.modl.backend.media.share;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface ShareableMedia {
    MediaKind kind();

    Optional<ShareSubject> shareable(String mediaId);

    Set<MediaShareExpiry> expiries();

    String publicUrl(String token);

    void lockForShare(String mediaId);

    PublicFile preparePublicFile(Server server, ShareSubject subject);

    PublicFileState adoptPublicFile(Server server, String mediaId, PublicFile file);

    Optional<String> releasePublicFile(String mediaId);

    List<String> mediaWithPublicFiles(@Nullable String afterId, int limit);

    record ShareSubject(String mediaId, String description) {
    }

    record PublicFile(String storageKey, long size, boolean written, @Nullable String replacedKey) {
        public static PublicFile existing(String storageKey) {
            return new PublicFile(storageKey, 0L, false, null);
        }

        public static PublicFile written(String storageKey, long size, @Nullable String replacedKey) {
            return new PublicFile(storageKey, size, true, replacedKey);
        }
    }

    enum PublicFileState {
        IN_PLACE,
        SUPERSEDED,
        MISSING
    }
}
