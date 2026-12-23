package gg.modl.backend.media.attach;

import gg.modl.backend.media.MediaKind;
import java.util.Optional;

public interface AttachableMedia {
    MediaKind kind();

    Optional<AttachCandidate> find(String mediaId);
}
