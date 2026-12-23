package gg.modl.backend.ticket.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.util.Collection;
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
    private final TicketMediaRepository ticketMedia;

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
        return ticket.getId() != null && accessKey != null && !accessKey.isEmpty();
    }

    @Nullable
    public String replay(Ticket ticket, @Nullable String attachedReplayId) {
        return attachedReplayId == null ? ticket.getReplayUrl() : publicUrls.replay(attachedReplayId);
    }

    public Map<String, String> replays(Collection<Ticket> tickets) {
        Map<String, List<TicketMedia>> attached = ticketMedia.listByTickets(tickets.stream().map(Ticket::getId).toList());
        Map<String, String> links = new HashMap<>();
        for (Ticket ticket : tickets) {
            String link = replay(ticket, firstReplayId(attached.getOrDefault(ticket.getId(), List.of())));
            if (link != null) {
                links.put(ticket.getId(), link);
            }
        }
        return links;
    }

    @Nullable
    private static String firstReplayId(List<TicketMedia> attached) {
        return attached.stream().filter(media -> media.kind() == MediaKind.REPLAY).map(TicketMedia::mediaId).findFirst().orElse(null);
    }
}
