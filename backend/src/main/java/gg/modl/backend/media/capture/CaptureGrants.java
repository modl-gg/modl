package gg.modl.backend.media.capture;

import gg.modl.backend.media.MediaKind;
import java.util.Optional;

public interface CaptureGrants {
    Optional<CaptureGrant> claim(MediaKind kind, String requestId, String serverName, String targetUuid);

    void restore(CaptureGrant grant);

    void recordMedia(CaptureGrant grant, String mediaId);
}
