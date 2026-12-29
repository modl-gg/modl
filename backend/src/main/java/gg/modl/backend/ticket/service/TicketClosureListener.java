package gg.modl.backend.ticket.service;

import gg.modl.backend.punishment.view.PunishmentIssuer;

public interface TicketClosureListener {
    void closedWithoutAction(ClosedTicket ticket, PunishmentIssuer closedBy);
}
