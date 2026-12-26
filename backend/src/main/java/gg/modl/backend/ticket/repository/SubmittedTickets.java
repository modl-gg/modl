package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.ticket.data.TicketStatus;
import org.jooq.Condition;

public final class SubmittedTickets {
    private SubmittedTickets() {
    }

    public static Condition submitted() {
        return TICKETS.STATUS.ne(TicketStatus.UNFINISHED.getId());
    }
}
