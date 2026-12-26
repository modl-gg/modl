package gg.modl.backend.ticket.service;

import gg.modl.backend.ticket.data.Ticket;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerTicketVisibility {
    private final AutomodTicketIndex automodTickets;

    public static boolean linkable(Ticket ticket) {
        return !ticket.isHidden() && !ticket.filedWithoutPlayer();
    }

    public boolean visibleToPlayer(Ticket ticket) {
        return !visibleToPlayer(List.of(ticket)).isEmpty();
    }

    public List<Ticket> visibleToPlayer(Collection<Ticket> tickets) {
        List<Ticket> linkable = tickets.stream().filter(PlayerTicketVisibility::linkable).toList();
        if (linkable.isEmpty()) {
            return List.of();
        }
        Set<String> automod = automodTickets.automodAmong(linkable);
        return linkable.stream().filter(ticket -> !automod.contains(ticket.getId())).toList();
    }
}
