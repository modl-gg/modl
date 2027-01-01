package gg.modl.backend.ticket.dto.response;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record TicketMediaView(MediaKind kind, String id, MediaStatus status, @Nullable String targetName, int durationMs,
                              int trackCount, Instant capturedAt) {
    public TicketMediaView withoutVoiceDetails() {
        return kind == MediaKind.VOICE ? new TicketMediaView(kind, id, status, null, 0, 0, capturedAt) : this;
    }
}
