package gg.modl.backend.ticket.service;

import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.repository.TicketSummary;
import org.jspecify.annotations.Nullable;

public record ClosedTicket(String id, @Nullable TicketCategory type, @Nullable String creatorName) {
    public static ClosedTicket of(Ticket ticket) {
        return new ClosedTicket(ticket.getId(), ticket.getType(), ticket.getCreatorName());
    }

    public static ClosedTicket of(TicketSummary ticket) {
        return new ClosedTicket(ticket.getId(), ticket.getType(), ticket.getCreatorName());
    }
}
