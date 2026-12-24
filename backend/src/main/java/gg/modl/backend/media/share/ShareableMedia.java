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

    default Optional<PublicFile> preparePublicFile(Server server, ShareSubject subject) {
        return Optional.empty();
    }

    default PublicFileState adoptPublicFile(String mediaId, PublicFile file) {
        return PublicFileState.IN_PLACE;
    }

    default Optional<String> releasePublicFile(String mediaId) {
        return Optional.empty();
    }

    default List<String> mediaWithPublicFiles(@Nullable String afterId, int limit) {
        return List.of();
    }

    record ShareSubject(String mediaId, String description) {
    }

    record PublicFile(String storageKey, boolean written, @Nullable String replacedKey) {
        public static PublicFile existing(String storageKey) {
            return new PublicFile(storageKey, false, null);
        }

        public static PublicFile written(String storageKey, @Nullable String replacedKey) {
            return new PublicFile(storageKey, true, replacedKey);
        }
    }

    enum PublicFileState {
        IN_PLACE,
        SUPERSEDED,
        MISSING
    }
}
