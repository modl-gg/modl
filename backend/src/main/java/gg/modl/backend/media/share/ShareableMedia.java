package gg.modl.backend.media.share;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import java.util.Optional;
import java.util.Set;

public interface ShareableMedia {
    MediaKind kind();

    Optional<ShareSubject> shareable(String mediaId);

    Set<MediaShareExpiry> expiries();

    String publicUrl(String token);

    default Optional<DerivedShareFile> derive(Server server, ShareSubject subject) {
        return Optional.empty();
    }

    record ShareSubject(String mediaId, String description) {
    }

    record DerivedShareFile(String storageKey, String sha256) {
    }
}
