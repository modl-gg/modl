package gg.modl.backend.ticket.data;

import gg.modl.backend.media.MediaKind;
import java.time.Instant;

public record TicketMedia(String ticketId, MediaKind kind, String mediaId, Instant attachedAt) {
}
