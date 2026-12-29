package gg.modl.backend.ticket.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.media.TicketMediaViews;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketPublicLinks {
    private final PublicUrls publicUrls;
    private final TicketMediaViews mediaViews;

    @Nullable
    public String of(Ticket ticket) {
        return hasPublicLink(ticket) ? publicUrls.ticket(ticket.getId(), ticket.getPublicAccessKey()) : null;
    }

    @Nullable
    public String path(Ticket ticket) {
        return hasPublicLink(ticket) ? publicUrls.ticketPath(ticket.getId(), ticket.getPublicAccessKey()) : null;
    }

    private static boolean hasPublicLink(Ticket ticket) {
        String accessKey = ticket.getPublicAccessKey();
        return ticket.getId() != null && accessKey != null && !accessKey.isEmpty() && PlayerTicketVisibility.linkable(ticket);
    }

    @Nullable
    public String replay(List<TicketMediaView> attached) {
        return attached.stream()
            .filter(media -> media.kind() == MediaKind.REPLAY && media.status().attachable())
            .findFirst()
            .map(media -> publicUrls.replay(media.id()))
            .orElse(null);
    }

    public Map<String, String> replays(Collection<Ticket> tickets) {
        Map<String, List<TicketMediaView>> attached = mediaViews.ofTickets(tickets.stream().map(Ticket::getId).toList(),
            EnumSet.of(MediaKind.REPLAY));
        Map<String, String> links = new HashMap<>();
        for (Ticket ticket : tickets) {
            String link = replay(attached.getOrDefault(ticket.getId(), List.of()));
            if (link != null) {
                links.put(ticket.getId(), link);
            }
        }
        return links;
    }
}
