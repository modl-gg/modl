package gg.modl.backend.ticket.service;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.ticket.data.Ticket;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketPublicLinks {
    private final PublicUrls publicUrls;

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
    public String replay(Ticket ticket) {
        String replayId = ticket.getReplayId();
        return replayId == null || replayId.isBlank() ? ticket.getReplayUrl() : publicUrls.replay(replayId);
    }
}
