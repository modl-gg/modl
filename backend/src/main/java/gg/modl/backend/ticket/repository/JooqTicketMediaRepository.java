package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_MEDIA;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.jooq.tables.records.TicketMediaRecord;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqTicketMediaRepository implements TicketMediaRepository {
    private final DSLContext dsl;
    private final InsertIfAbsent insertIfAbsent;

    @Override
    public boolean attach(TicketMedia media) {
        TicketMediaRecord row = new TicketMediaRecord();
        row.setTicketId(TextLimits.require(TICKET_MEDIA.TICKET_ID, media.ticketId()));
        row.setMediaKind(TextLimits.require(TICKET_MEDIA.MEDIA_KIND, media.kind().id()));
        row.setMediaId(TextLimits.require(TICKET_MEDIA.MEDIA_ID, media.mediaId()));
        row.setAttachedAt(media.attachedAt());
        return insertIfAbsent.onPrimaryKey(TICKET_MEDIA).insert(row);
    }

    @Override
    public List<TicketMedia> listByTicket(String ticketId) {
        return listByTickets(List.of(ticketId), EnumSet.allOf(MediaKind.class)).getOrDefault(ticketId, List.of());
    }

    @Override
    public Map<String, List<TicketMedia>> listByTickets(Collection<String> ticketIds, Set<MediaKind> kinds) {
        if (kinds.isEmpty()) {
            return Map.of();
        }
        List<String> kindIds = kinds.stream().map(MediaKind::id).sorted().toList();
        List<String> keys = ticketIds.stream().filter(id -> TextLimits.canMatch(TICKET_MEDIA.TICKET_ID, id)).distinct().sorted().toList();
        return InClauseChunks.<String, TicketMedia>collect(keys, chunk -> dsl.selectFrom(TICKET_MEDIA)
                .where(TICKET_MEDIA.TICKET_ID.in(chunk))
                .and(TICKET_MEDIA.MEDIA_KIND.in(kindIds))
                .orderBy(TICKET_MEDIA.TICKET_ID, TICKET_MEDIA.ATTACHED_AT, TICKET_MEDIA.MEDIA_KIND, TICKET_MEDIA.MEDIA_ID)
                .fetch(row -> new TicketMedia(row.getTicketId(), MediaKind.fromId(row.getMediaKind()).orElseThrow(), row.getMediaId(),
                    row.getAttachedAt())))
            .stream()
            .collect(groupingBy(TicketMedia::ticketId, LinkedHashMap::new, toList()));
    }

    @Override
    public Map<String, Set<String>> ticketIdsByMediaId(MediaKind kind, Collection<String> mediaIds) {
        return InClauseChunks.<String, Record2<String, String>>collect(matchable(mediaIds), chunk -> dsl
                .select(TICKET_MEDIA.MEDIA_ID, TICKET_MEDIA.TICKET_ID)
                .from(TICKET_MEDIA)
                .where(TICKET_MEDIA.MEDIA_KIND.eq(kind.id()))
                .and(TICKET_MEDIA.MEDIA_ID.in(chunk))
                .fetch())
            .stream()
            .collect(groupingBy(Record2::value1, mapping(Record2::value2, toSet())));
    }

    @Override
    public Set<String> findHeldByUnresolvedTicket(MediaKind kind, Collection<String> mediaIds) {
        return Set.copyOf(InClauseChunks.<String, String>collect(matchable(mediaIds), chunk -> dsl
            .selectDistinct(TICKET_MEDIA.MEDIA_ID)
            .from(TICKET_MEDIA)
            .join(TICKETS).on(TICKETS.ID.eq(TICKET_MEDIA.TICKET_ID))
            .where(TICKET_MEDIA.MEDIA_KIND.eq(kind.id()))
            .and(TICKET_MEDIA.MEDIA_ID.in(chunk))
            .and(TICKETS.STATUS.ne(TicketStatus.CLOSED.getId()))
            .fetch(TICKET_MEDIA.MEDIA_ID)));
    }

    @Override
    public List<OpenReport> findOpenChatReportsWithoutAnalysis(MediaKind kind, OpenReport after, Instant createdBefore, int limit) {
        return dsl.selectDistinct(TICKETS.CREATED_AT, TICKETS.ID)
            .from(TICKETS)
            .join(TICKET_MEDIA).on(TICKET_MEDIA.TICKET_ID.eq(TICKETS.ID))
            .where(TICKET_MEDIA.MEDIA_KIND.eq(kind.id()))
            .and(TICKETS.TYPE.eq(TicketCategory.CHAT.getId()))
            .and(TICKETS.STATUS.ne(TicketStatus.CLOSED.getId()))
            .and(TICKETS.AI_ANALYSIS_JSON.isNull())
            .and(TICKETS.CREATED_AT.gt(after.createdAt())
                .or(TICKETS.CREATED_AT.eq(after.createdAt()).and(TICKETS.ID.gt(after.id()))))
            .and(TICKETS.CREATED_AT.lt(createdBefore))
            .orderBy(TICKETS.CREATED_AT, TICKETS.ID)
            .limit(limit)
            .fetch(record -> new OpenReport(record.value1(), record.value2()));
    }

    @Override
    public long clear(MediaKind kind, Collection<String> mediaIds) {
        return InClauseChunks.<String>sum(matchable(mediaIds), chunk -> dsl.deleteFrom(TICKET_MEDIA)
            .where(TICKET_MEDIA.MEDIA_KIND.eq(kind.id()))
            .and(TICKET_MEDIA.MEDIA_ID.in(chunk))
            .execute());
    }

    private static List<String> matchable(Collection<String> mediaIds) {
        return mediaIds.stream().filter(id -> TextLimits.canMatch(TICKET_MEDIA.MEDIA_ID, id)).distinct().sorted().toList();
    }
}
