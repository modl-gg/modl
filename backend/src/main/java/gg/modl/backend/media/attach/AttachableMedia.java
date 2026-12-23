package gg.modl.backend.media.attach;

import gg.modl.backend.media.MediaKind;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AttachableMedia {
    MediaKind kind();

    Optional<AttachCandidate> find(String mediaId);

    List<AttachCandidate> findAll(Collection<String> mediaIds);
}
