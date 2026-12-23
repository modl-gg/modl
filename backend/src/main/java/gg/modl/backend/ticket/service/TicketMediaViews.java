package gg.modl.backend.ticket.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
        return ofTickets(List.of(ticketId)).getOrDefault(ticketId, List.of());
    }

    public Map<String, List<TicketMediaView>> ofTickets(Collection<String> ticketIds) {
        return ofTickets(ticketIds, EnumSet.allOf(MediaKind.class));
    }

    public Map<String, List<TicketMediaView>> ofTickets(Collection<String> ticketIds, Set<MediaKind> resolved) {
        Map<String, List<TicketMedia>> attached = new LinkedHashMap<>();
        ticketMedia.listByTickets(ticketIds).forEach((ticketId, media) ->
            attached.put(ticketId, media.stream().filter(entry -> resolved.contains(entry.kind())).toList()));
        Map<MediaKind, Map<String, AttachCandidate>> found = candidates(attached.values().stream().flatMap(List::stream).toList());
        Map<String, List<TicketMediaView>> views = new LinkedHashMap<>();
        attached.forEach((ticketId, media) -> views.put(ticketId, media.stream()
            .map(entry -> Optional.ofNullable(found.getOrDefault(entry.kind(), Map.of()).get(entry.mediaId()))
                .map(candidate -> new TicketMediaView(entry.kind(), entry.mediaId(), candidate.status(),
                    candidate.summary().targetName(), candidate.summary().durationMs(), candidate.summary().trackCount(),
                    candidate.summary().capturedAt())))
            .flatMap(Optional::stream)
            .toList()));
        return views;
    }

    private Map<MediaKind, Map<String, AttachCandidate>> candidates(List<TicketMedia> attached) {
        Map<MediaKind, Map<String, AttachCandidate>> found = new EnumMap<>(MediaKind.class);
        attached.stream().collect(Collectors.groupingBy(TicketMedia::kind, () -> new EnumMap<>(MediaKind.class),
                Collectors.mapping(TicketMedia::mediaId, Collectors.toList())))
            .forEach((kind, ids) -> Optional.ofNullable(kinds.get(kind)).ifPresent(media -> found.put(kind,
                media.findAll(ids.stream().distinct().toList()).stream()
                    .collect(Collectors.toMap(AttachCandidate::mediaId, Function.identity())))));
        return found;
    }
}
