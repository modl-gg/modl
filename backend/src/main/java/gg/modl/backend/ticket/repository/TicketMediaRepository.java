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

    List<OpenReport> findOpenChatReportsWithoutAnalysis(MediaKind kind, OpenReport after, Instant createdBefore, int limit);

    record OpenReport(Instant createdAt, String id) implements Comparable<OpenReport> {
        public static OpenReport startingAt(Instant createdAt) {
            return new OpenReport(createdAt, "");
        }

        @Override
        public int compareTo(OpenReport other) {
            int byTime = createdAt.compareTo(other.createdAt);
            return byTime != 0 ? byTime : id.compareTo(other.id);
        }
    }
}
