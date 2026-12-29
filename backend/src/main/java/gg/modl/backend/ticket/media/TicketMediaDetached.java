package gg.modl.backend.ticket.media;

import gg.modl.backend.media.MediaKind;
import java.util.Set;

public record TicketMediaDetached(MediaKind kind, Set<String> ticketIds) {
    public TicketMediaDetached {
        ticketIds = Set.copyOf(ticketIds);
    }
}
