package gg.modl.backend.ticket.repository;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.TicketMedia;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface TicketMediaRepository {
    boolean attach(TicketMedia media);

    List<TicketMedia> listByTicket(String ticketId);

    Map<String, List<TicketMedia>> listByTickets(Collection<String> ticketIds, Set<MediaKind> kinds);

    Map<String, Set<String>> ticketIdsByMediaId(MediaKind kind, Collection<String> mediaIds);

    Set<String> findHeldByUnresolvedTicket(MediaKind kind, Collection<String> mediaIds);

    List<String> findMediaIds(MediaKind kind, @Nullable String afterId, int limit);

    long clear(MediaKind kind, Collection<String> mediaIds);
}
