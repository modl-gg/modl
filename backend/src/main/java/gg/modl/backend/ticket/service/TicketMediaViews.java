package gg.modl.backend.ticket.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class TicketMediaViews {
    private final TicketMediaRepository ticketMedia;
    private final Map<MediaKind, AttachableMedia> kinds = new EnumMap<>(MediaKind.class);

    public TicketMediaViews(TicketMediaRepository ticketMedia, List<AttachableMedia> attachable) {
        this.ticketMedia = ticketMedia;
        attachable.forEach(media -> kinds.put(media.kind(), media));
    }

    public List<TicketMediaView> of(String ticketId) {
        return ticketMedia.listByTicket(ticketId).stream()
            .map(this::view)
            .flatMap(Optional::stream)
            .toList();
    }

    private Optional<TicketMediaView> view(TicketMedia media) {
        return Optional.ofNullable(kinds.get(media.kind()))
            .flatMap(kind -> kind.find(media.mediaId()))
            .map(AttachCandidate::status)
            .map(status -> new TicketMediaView(media.kind(), media.mediaId(), status));
    }
}
