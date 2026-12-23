package gg.modl.backend.ticket.repository;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.TicketMedia;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface TicketMediaRepository {
    boolean attach(TicketMedia media);

    List<TicketMedia> listByTicket(String ticketId);

    Map<String, List<TicketMedia>> listByTickets(Collection<String> ticketIds, Set<MediaKind> kinds);

    Map<String, Set<String>> ticketIdsByMediaId(MediaKind kind, Collection<String> mediaIds);

    Set<String> findHeldByUnresolvedTicket(MediaKind kind, Collection<String> mediaIds);

    long clear(MediaKind kind, Collection<String> mediaIds);

    List<String> findOpenReportsWithoutAnalysis(MediaKind kind, Instant createdFrom, Instant createdBefore, int limit);
}
