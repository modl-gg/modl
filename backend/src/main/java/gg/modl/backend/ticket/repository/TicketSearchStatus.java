package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.ticket.data.TicketStatus;
import org.jooq.Condition;
import org.jspecify.annotations.Nullable;

enum TicketSearchStatus {
    SUBMITTED,
    OPEN,
    CLOSED,
    UNFINISHED;

    static TicketSearchStatus requested(@Nullable String status) {
        return TicketStatus.find(status).map(TicketSearchStatus::of).orElse(SUBMITTED);
    }

    static TicketSearchStatus ofRow(String storedStatus, boolean locked) {
        if (TicketStatus.fromStored(storedStatus) == TicketStatus.UNFINISHED) {
            return UNFINISHED;
        }
        return locked ? CLOSED : OPEN;
    }

    private static TicketSearchStatus of(TicketStatus status) {
        return switch (status) {
            case UNFINISHED -> UNFINISHED;
            case OPEN -> OPEN;
            case CLOSED -> CLOSED;
        };
    }

    Condition condition() {
        return switch (this) {
            case SUBMITTED -> SubmittedTickets.submitted();
            case OPEN -> SubmittedTickets.submitted().and(TICKETS.IS_LOCKED.eq(false));
            case CLOSED -> SubmittedTickets.submitted().and(TICKETS.IS_LOCKED.eq(true));
            case UNFINISHED -> TICKETS.STATUS.eq(TicketStatus.UNFINISHED.getId());
        };
    }

    boolean includes(TicketSearchStatus row) {
        return this == row || (this == SUBMITTED && row != UNFINISHED);
    }
}
