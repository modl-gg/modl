package gg.modl.backend.media.capture;

import gg.modl.backend.media.MediaKind;
import org.jspecify.annotations.Nullable;

public record CaptureGrant(MediaKind kind, String requestId, String serverName, String targetUuid,
                           CaptureRequesterKind requesterKind, @Nullable String requesterId) {
}
