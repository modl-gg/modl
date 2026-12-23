package gg.modl.backend.ticket.service;

import gg.modl.backend.media.MediaKind;
import java.util.List;

public record TicketMediaAttached(String ticketId, List<MediaKind> kinds) {
    public TicketMediaAttached {
        kinds = List.copyOf(kinds);
    }
}
