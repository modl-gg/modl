package gg.modl.backend.media.upload;

import gg.modl.backend.media.MediaStatus;
import org.jspecify.annotations.Nullable;

public interface PendingUpload {
    String mediaId();

    MediaStatus status();

    @Nullable String storageKey();
}
