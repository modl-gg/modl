package gg.modl.backend.ticket.service;

import gg.modl.backend.player.service.PunishmentIssuer;

public interface TicketClosureListener {
    void closedWithoutAction(String ticketId, PunishmentIssuer closedBy);
}
