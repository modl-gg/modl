package gg.modl.backend.media.hold;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OpenTicketMediaHold implements MediaHold {
    private final TicketMediaRepository ticketMedia;

    @Override
    public Set<String> held(Server server, MediaKind kind, List<String> mediaIds) {
        return ticketMedia.findHeldByUnresolvedTicket(kind, mediaIds);
    }
}
