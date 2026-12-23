package gg.modl.backend.ticket.dto.response;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;

public record TicketMediaView(MediaKind kind, String id, MediaStatus status) {
}
