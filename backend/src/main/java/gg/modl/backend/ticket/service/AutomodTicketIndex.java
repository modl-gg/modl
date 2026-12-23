package gg.modl.backend.ticket.service;

import gg.modl.backend.ticket.data.Ticket;
import java.util.Collection;
import java.util.Set;

public interface AutomodTicketIndex {
    Set<String> automodAmong(Collection<Ticket> tickets);
}
