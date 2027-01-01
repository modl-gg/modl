package gg.modl.backend.ticket.dto.response;

import org.jspecify.annotations.Nullable;

public record OpenedTicket(TicketResponse ticket, @Nullable String publicUrl) {
    public String id() {
        return ticket.id();
    }
}
