package gg.modl.backend.ticket.repository;

import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public interface TicketRepository {
    boolean insertIfAbsent(Ticket ticket);

    Optional<Ticket> findById(String id);

    List<ListedTicket> findListedByIds(Collection<String> ids);

    List<TicketSummary> findSummaries(Collection<String> ids);

    TicketSearchPage search(TicketSearchFilter filter, TicketSortOption sort, int page, int limit);

    List<TicketSummary> findByPlayer(String playerUuid);

    List<ListedTicket> findMinecraftTickets(@Nullable TicketStatus status, @Nullable String type, int limit);

    List<ListedTicket> findReports(@Nullable TicketStatus status, @Nullable String playerUuid, @Nullable String type, int limit);

    List<OpenReport> findOpenReportsWithoutAnalysis(OpenReport after, Instant createdBefore, int limit);

    List<Ticket> findRecentByCreator(String creatorUuid, int limit);

    List<Ticket> findPlayerTicketsWithReplay(String playerUuid, int limit);

    List<TicketSummary> findAppealSummariesByPunishmentId(String punishmentId);

    List<Ticket> findNewestCreatedSince(Instant since, int limit);

    List<TicketSummary> findRecentAssignedWithReplies(String assignee, int limit);

    List<ReplyStamp> findReplyStamps(Collection<String> ticketIds, Instant after);

    Map<String, TicketReply> findReplies(Map<String, Integer> seqByTicketId);

    void appendReply(String id, TicketReply reply, Instant now);

    void appendNote(String id, TicketNote note, Instant now);

    void reassignReplies(String id, Collection<String> replyIds, String authorName, @Nullable String creatorIdentifier);

    void addTags(String id, Collection<String> tags, Instant now);

    void removeTags(String id, Collection<String> tags, Instant now);

    void retireTags(Map<String, String> renamed, Collection<String> removed);

    void replaceAssignees(String id, Collection<String> assignees, Instant now);

    void lock(Collection<String> ids);

    boolean addAssignee(String id, String assignee, Instant now);

    boolean removeAssignee(String id, String assignee, Instant now);

    void renameAssignees(Map<String, String> newNameByOldName);

    void releaseAssignee(String assignee);

    boolean isAssignee(String name);

    void updateHeader(String id, int expectedVersion, TicketHeaderPatch patch);

    long deleteDrafts(Instant updatedBefore, int batchSize);

    Map<String, TicketReply> firstReplies(Collection<String> ticketIds);

    Optional<ThreadSize> lockThreadSize(String id);

    int storedCharacters(TicketReply reply);

    int storedCharacters(TicketNote note);
}
