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
import java.util.function.Function;
import java.util.stream.Collectors;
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
        List<TicketMedia> attached = ticketMedia.listByTicket(ticketId);
        Map<MediaKind, Map<String, AttachCandidate>> found = new EnumMap<>(MediaKind.class);
        attached.stream().collect(Collectors.groupingBy(TicketMedia::kind, () -> new EnumMap<>(MediaKind.class),
                Collectors.mapping(TicketMedia::mediaId, Collectors.toList())))
            .forEach((kind, ids) -> Optional.ofNullable(kinds.get(kind)).ifPresent(media -> found.put(kind,
                media.findAll(ids).stream().collect(Collectors.toMap(AttachCandidate::mediaId, Function.identity())))));
        return attached.stream()
            .map(media -> Optional.ofNullable(found.getOrDefault(media.kind(), Map.of()).get(media.mediaId()))
                .map(candidate -> new TicketMediaView(media.kind(), media.mediaId(), candidate.status(),
                    candidate.summary().targetName(), candidate.summary().durationMs(), candidate.summary().trackCount())))
            .flatMap(Optional::stream)
            .toList();
    }
}
