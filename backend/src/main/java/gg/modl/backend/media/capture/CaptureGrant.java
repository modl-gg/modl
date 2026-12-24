package gg.modl.backend.media.capture;

import gg.modl.backend.media.MediaKind;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record CaptureGrant(MediaKind kind, String requestId, String serverName, String targetUuid,
                           CaptureRequesterKind requesterKind, @Nullable String requesterId, @Nullable String ticketId) {
    public Optional<String> ticketToAttach() {
        return requesterKind == CaptureRequesterKind.BACKEND ? Optional.ofNullable(ticketId) : Optional.empty();
    }
}
