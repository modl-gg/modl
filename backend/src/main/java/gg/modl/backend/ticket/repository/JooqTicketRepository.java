package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_ASSIGNEES;
import static gg.modl.backend.database.jooq.Tables.TICKET_NOTES;
import static gg.modl.backend.database.jooq.Tables.TICKET_REPLIES;
import static gg.modl.backend.database.jooq.Tables.TICKET_TAGS;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

import gg.modl.backend.database.ChildRows;
import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.Keyset;
import gg.modl.backend.database.Upserts;
import gg.modl.backend.database.failure.ConcurrentUpdateException;
import gg.modl.backend.database.jooq.tables.TicketReplies;
import gg.modl.backend.database.jooq.tables.records.TicketAssigneesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketNotesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketRepliesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketTagsRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.storage.StorageKeyMentions;
import gg.modl.backend.storage.repository.FileReferences;
import gg.modl.backend.ticket.assignment.TicketAssigneeUtil;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jooq.Condition;
import org.jooq.Cursor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record3;
import org.jooq.SortField;
import org.jooq.Table;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
public class JooqTicketRepository implements TicketRepository {
    static final int UNPAGED_LIST_LIMIT = 500;

    private static final int MINECRAFT_LIST_LIMIT = 100;
    private static final int CREATOR_LIST_LIMIT = 50;
    private static final int SCAN_FETCH_SIZE = 500;
    private static final Comparator<TicketsRecord> CREATED_FIRST = Comparator.comparing(TicketsRecord::getCreatedAt)
        .thenComparing(TicketsRecord::getId);
    private static final List<Field<?>> SUMMARY_FIELDS = List.of(
        TICKETS.ID, TICKETS.TYPE, TICKETS.SUBJECT, TICKETS.STATUS, TICKETS.PRIORITY, TICKETS.CREATOR_UUID,
        TICKETS.CREATOR_NAME, TICKETS.REPORTED_PLAYER_NAME, TICKETS.REPORTED_PLAYER_UUID, TICKETS.IS_LOCKED,
        TICKETS.IS_HIDDEN, TICKETS.APPEAL_WORKFLOW_STATUS, TICKETS.APPEAL_PUNISHMENT_ID, TICKETS.PUBLIC_ACCESS_KEY,
        TICKETS.REPLY_COUNT, TICKETS.CREATED_AT, TICKETS.UPDATED_AT, TICKETS.VERSION);
    private static final List<Field<?>> ALL_FIELDS = List.of(TICKETS.fields());

    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;
    private final InsertIfAbsent insertIfAbsent;
    private final ChildRows childRows;
    private final TicketRows rows;
    private final FileReferences<?> fileReferences;

    public JooqTicketRepository(DSLContext dsl, UnitOfWork unitOfWork, InsertIfAbsent insertIfAbsent, Upserts upserts,
                                ChildRows childRows, JsonColumns json) {
        this.dsl = dsl;
        this.unitOfWork = unitOfWork;
        this.insertIfAbsent = insertIfAbsent;
        this.childRows = childRows;
        this.rows = new TicketRows(json);
        this.fileReferences = FileReferences.ofTickets(dsl, upserts);
    }

    @Override
    public boolean insertIfAbsent(Ticket ticket) {
        return unitOfWork.write(() -> insertTicket(ticket));
    }

    private boolean insertTicket(Ticket ticket) {
        TicketsRecord header = rows.header(ticket);
        if (!insertIfAbsent.onPrimaryKey(TICKETS).insert(header)) {
            return false;
        }
        String id = header.getId();
        insertTags(id, sortedValues(TICKET_TAGS.TAG, ticket.getTags()));
        insertAssignees(id, assigneeKeys(ticket.getAssignedTo()));
        Stream.Builder<@Nullable String> texts = Stream.builder();
        texts.add(header.getSubject()).add(header.getFormDataJson()).add(header.getDataJson());
        int replySeq = 0;
        for (TicketReply reply : Objects.requireNonNullElse(ticket.getReplies(), List.<TicketReply>of())) {
            TicketRepliesRecord row = rows.reply(id, reply, ticket.getCreated());
            row.setSeq(++replySeq);
            dsl.insertInto(TICKET_REPLIES).set(row).execute();
            texts.add(row.getContent()).add(row.getAttachmentsJson());
        }
        int noteSeq = 0;
        for (TicketNote note : Objects.requireNonNullElse(ticket.getNotes(), List.<TicketNote>of())) {
            TicketNotesRecord row = rows.note(id, note, ticket.getCreated());
            row.setSeq(++noteSeq);
            dsl.insertInto(TICKET_NOTES).set(row).execute();
            texts.add(row.getBody()).add(row.getAttachmentsJson());
        }
        fileReferences.record(childRows, id, header.getUpdatedAt(), StorageKeyMentions.in(texts.build()));
        return true;
    }

    @Override
    public Optional<Ticket> findById(String id) {
        return unitOfWork.read(() -> threads(dsl.selectFrom(TICKETS)
            .where(ColumnLookups.matches(TICKETS.ID, id))
            .fetch()).stream().findFirst());
    }

    @Override
    public List<ListedTicket> findListedByIds(Collection<String> ids) {
        return unitOfWork.read(() -> withDigests(InClauseChunks.collect(ticketKeys(ids),
                chunk -> dsl.selectFrom(TICKETS).where(TICKETS.ID.in(chunk)).fetch())
            .stream().sorted(CREATED_FIRST).toList()));
    }

    @Override
    public List<TicketSummary> findSummaries(Collection<String> ids) {
        return unitOfWork.read(() -> summaries(InClauseChunks.collect(ticketKeys(ids),
                chunk -> dsl.select(SUMMARY_FIELDS).from(TICKETS).where(TICKETS.ID.in(chunk)).fetchInto(TICKETS))
            .stream().sorted(Comparator.comparing(TicketsRecord::getId)).toList()));
    }

    @Override
    public TicketSearchPage search(TicketSearchFilter filter, TicketSortOption sort, int page, int limit) {
        return TicketConditions.hasFreeText(filter)
            ? unitOfWork.search(() -> searchText(filter, sort, page, limit))
            : unitOfWork.read(() -> searchIndexed(filter, sort, page, limit));
    }

    private TicketSearchPage searchText(TicketSearchFilter filter, TicketSortOption sort, int page, int limit) {
        TicketTextMatches matches = scanText(filter, sort);
        int served = TicketSearchPage.servedPage(page, matches.total(), limit);
        List<String> ids = matches.page(served, limit);
        Map<String, TicketsRecord> found = InClauseChunks.collect(ids,
                chunk -> dsl.select(SUMMARY_FIELDS).from(TICKETS).where(TICKETS.ID.in(chunk)).fetchInto(TICKETS))
            .stream().collect(toMap(TicketsRecord::getId, Function.identity()));
        List<TicketsRecord> ordered = ids.stream().flatMap(id -> Stream.ofNullable(found.get(id))).toList();
        return new TicketSearchPage(summaries(ordered), served, matches.total(), matches.counts());
    }

    private TicketTextMatches scanText(TicketSearchFilter filter, TicketSortOption sort) {
        TicketTextMatches matches = new TicketTextMatches(TicketSearchStatus.requested(filter.status()));
        try (Cursor<Record3<String, String, Boolean>> scanned = dsl.select(TICKETS.ID, TICKETS.STATUS, TICKETS.IS_LOCKED)
            .from(TICKETS)
            .where(TicketConditions.matching(filter))
            .orderBy(order(sort))
            .fetchSize(SCAN_FETCH_SIZE)
            .fetchLazy()) {
            for (Record3<String, String, Boolean> row : scanned) {
                matches.add(row.value1(), TicketSearchStatus.ofRow(row.value2(), row.value3()));
            }
        }
        return matches;
    }

    private TicketSearchPage searchIndexed(TicketSearchFilter filter, TicketSortOption sort, int page, int limit) {
        TicketSearchStatus requested = TicketSearchStatus.requested(filter.status());
        Condition matching = TicketConditions.matching(filter);
        TicketCounts counts = countSubmitted(matching);
        long total = switch (requested) {
            case SUBMITTED -> counts.open() + counts.closed();
            case OPEN -> counts.open();
            case CLOSED -> counts.closed();
            case UNFINISHED -> dsl.selectCount().from(TICKETS).where(matching).and(requested.condition()).fetchSingle().value1();
        };
        int served = TicketSearchPage.servedPage(page, total, limit);
        List<TicketsRecord> found = dsl.select(SUMMARY_FIELDS).from(TICKETS)
            .where(matching)
            .and(requested.condition())
            .orderBy(order(sort))
            .limit(limit)
            .offset((served - 1L) * limit)
            .fetchInto(TICKETS);
        return new TicketSearchPage(summaries(found), served, total, counts);
    }

    private TicketCounts countSubmitted(Condition matching) {
        Field<Integer> tickets = DSL.count();
        Map<Boolean, Integer> byLocked = dsl.select(TICKETS.IS_LOCKED, tickets).from(TICKETS)
            .where(matching)
            .and(SubmittedTickets.submitted())
            .groupBy(TICKETS.IS_LOCKED)
            .fetchMap(TICKETS.IS_LOCKED, tickets);
        return new TicketCounts(byLocked.getOrDefault(false, 0), byLocked.getOrDefault(true, 0));
    }

    @Override
    public List<TicketSummary> findByPlayer(String playerUuid) {
        return unitOfWork.read(() -> summaries(
            involving(SUMMARY_FIELDS, playerUuid, SubmittedTickets.submitted(), UNPAGED_LIST_LIMIT), Map.of()));
    }

    @Override
    public List<ListedTicket> findMinecraftTickets(@Nullable TicketStatus status, @Nullable String type, int limit) {
        return unitOfWork.read(() -> withDigests(dsl.selectFrom(TICKETS)
            .where(TicketConditions.minecraftType(type))
            .and(TicketConditions.minecraftStatus(status))
            .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
            .limit(Math.min(limit, MINECRAFT_LIST_LIMIT))
            .fetch()));
    }

    @Override
    public List<ListedTicket> findReports(@Nullable TicketStatus status, @Nullable String playerUuid, @Nullable String type,
                                          int limit) {
        Condition reportedPlayer = playerUuid == null || playerUuid.isBlank()
            ? DSL.noCondition()
            : isPlayer(TICKETS.REPORTED_PLAYER_UUID, playerUuid);
        return unitOfWork.read(() -> withDigests(dsl.selectFrom(TICKETS)
            .where(TicketConditions.reportType(type))
            .and(reportedPlayer)
            .and(TicketConditions.minecraftStatus(status))
            .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
            .limit(Math.min(limit, MINECRAFT_LIST_LIMIT))
            .fetch()));
    }

    @Override
    public List<OpenReport> findOpenReportsWithoutAnalysis(OpenReport after, Instant createdBefore, int limit) {
        return unitOfWork.read(() -> dsl.select(TICKETS.CREATED_AT, TICKETS.ID)
            .from(TICKETS)
            .where(TICKETS.TYPE.eq(TicketCategory.CHAT.getId()).or(TicketConditions.media(List.of(MediaKind.VOICE))))
            .and(TICKETS.STATUS.ne(TicketStatus.CLOSED.getId()))
            .and(TICKETS.AI_ANALYSIS_JSON.isNull())
            .and(Keyset.after(TICKETS.CREATED_AT, after.createdAt(), TICKETS.ID, after.id()))
            .and(TICKETS.CREATED_AT.lt(createdBefore))
            .orderBy(TICKETS.CREATED_AT, TICKETS.ID)
            .limit(limit)
            .fetch(row -> new OpenReport(row.value1(), row.value2())));
    }

    @Override
    public List<Ticket> findRecentByCreator(String creatorUuid, int limit) {
        return unitOfWork.read(() -> listed(dsl.selectFrom(TICKETS)
            .where(isPlayer(TICKETS.CREATOR_UUID, creatorUuid))
            .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
            .limit(Math.min(limit, CREATOR_LIST_LIMIT))
            .fetch()));
    }

    @Override
    public List<Ticket> findPlayerTicketsWithReplay(String playerUuid, int limit) {
        return unitOfWork.read(() -> listed(involving(ALL_FIELDS, playerUuid, TicketConditions.media(List.of(MediaKind.REPLAY)),
            Math.min(limit, MINECRAFT_LIST_LIMIT))));
    }

    @Override
    public List<TicketSummary> findAppealSummariesByPunishmentId(String punishmentId) {
        return unitOfWork.read(() -> summaries(dsl.select(SUMMARY_FIELDS).from(TICKETS)
            .where(ColumnLookups.matches(TICKETS.APPEAL_PUNISHMENT_ID, punishmentId))
            .and(TICKETS.TYPE.eq(TicketCategory.APPEAL.getId()))
            .orderBy(TICKETS.CREATED_AT, TICKETS.ID)
            .fetchInto(TICKETS)));
    }

    @Override
    public List<Ticket> findNewestCreatedSince(Instant since, int limit) {
        return unitOfWork.read(() -> listed(dsl.selectFrom(TICKETS)
            .where(TICKETS.CREATED_AT.ge(since))
            .and(SubmittedTickets.submitted())
            .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
            .limit(limit)
            .fetch()));
    }

    @Override
    public List<TicketSummary> findRecentAssignedWithReplies(String assignee, int limit) {
        return unitOfWork.read(() -> summaries(dsl.select(SUMMARY_FIELDS).from(TICKETS)
            .where(TICKETS.ID.in(DSL.select(TICKET_ASSIGNEES.TICKET_ID).from(TICKET_ASSIGNEES)
                .where(ColumnLookups.matches(TICKET_ASSIGNEES.ASSIGNEE, assignee))))
            .and(activeWithReplies())
            .orderBy(TICKETS.UPDATED_AT.desc(), TICKETS.ID.desc())
            .limit(limit)
            .fetchInto(TICKETS)));
    }

    @Override
    public List<ReplyStamp> findReplyStamps(Collection<String> ticketIds, Instant after) {
        return unitOfWork.read(() -> InClauseChunks.collect(ticketKeys(ticketIds), chunk -> dsl
                .select(TICKET_REPLIES.TICKET_ID, TICKET_REPLIES.SEQ, TICKET_REPLIES.CREATED_AT, TICKET_REPLIES.IS_STAFF,
                    TICKET_REPLIES.AUTHOR_NAME, TICKET_REPLIES.AUTHOR_ID)
                .from(TICKET_REPLIES)
                .where(TICKET_REPLIES.TICKET_ID.in(chunk))
                .and(TICKET_REPLIES.CREATED_AT.gt(after))
                .orderBy(TICKET_REPLIES.TICKET_ID, TICKET_REPLIES.SEQ)
                .fetch(row -> new ReplyStamp(row.value1(), row.value2(), row.value3(), row.value4(), row.value5(), row.value6()))));
    }

    @Override
    public Map<String, TicketReply> findReplies(Map<String, Integer> seqByTicketId) {
        List<Condition> keys = seqByTicketId.entrySet().stream()
            .map(entry -> ColumnLookups.matches(TICKET_REPLIES.TICKET_ID, entry.getKey())
                .and(TICKET_REPLIES.SEQ.eq(entry.getValue())))
            .toList();
        Map<String, TicketReply> found = new LinkedHashMap<>();
        unitOfWork.read(() -> namedReplies(InClauseChunks.collect(keys,
            chunk -> dsl.selectFrom(TICKET_REPLIES).where(DSL.or(chunk)).fetch()))).forEach(found::put);
        return found;
    }

    @Override
    public void appendReply(String id, TicketReply reply, Instant now) {
        TicketRepliesRecord row = rows.reply(id, reply, now);
        Set<String> mentioned = StorageKeyMentions.in(Stream.of(row.getContent(), row.getAttachmentsJson()));
        unitOfWork.write(() -> {
            childRows.append(
                () -> dsl.update(TICKETS)
                    .set(TICKETS.REPLY_COUNT, TICKETS.REPLY_COUNT.plus(1))
                    .set(TICKETS.UPDATED_AT, now)
                    .where(TICKETS.ID.eq(row.getTicketId()))
                    .execute(),
                TICKET_REPLIES, TICKET_REPLIES.TICKET_ID, TICKET_REPLIES.SEQ, row);
            fileReferences.record(childRows, row.getTicketId(), now, mentioned);
        });
    }

    @Override
    public void appendNote(String id, TicketNote note, Instant now) {
        TicketNotesRecord row = rows.note(id, note, now);
        Set<String> mentioned = StorageKeyMentions.in(Stream.of(row.getBody(), row.getAttachmentsJson()));
        unitOfWork.write(() -> {
            childRows.append(() -> touch(row.getTicketId(), now),
                TICKET_NOTES, TICKET_NOTES.TICKET_ID, TICKET_NOTES.SEQ, row);
            fileReferences.record(childRows, row.getTicketId(), now, mentioned);
        });
    }

    @Override
    public void reassignReplies(String id, Collection<String> replyIds, String authorName, @Nullable String creatorIdentifier) {
        String name = TextLimits.require(TICKET_REPLIES.AUTHOR_NAME, authorName);
        String nameLower = TextLimits.require(TICKET_REPLIES.AUTHOR_NAME_LOWER, StaffNameKey.of(authorName));
        String identifier = TextLimits.requireIfPresent(TICKET_REPLIES.CREATOR_IDENTIFIER, creatorIdentifier);
        List<String> replies = ColumnLookups.matchable(TICKET_REPLIES.ID, replyIds);
        unitOfWork.write(() -> {
            for (List<String> chunk : InClauseChunks.of(replies)) {
                dsl.update(TICKET_REPLIES)
                    .set(TICKET_REPLIES.AUTHOR_NAME, name)
                    .set(TICKET_REPLIES.AUTHOR_NAME_LOWER, nameLower)
                    .set(TICKET_REPLIES.CREATOR_IDENTIFIER, identifier)
                    .where(ColumnLookups.matches(TICKET_REPLIES.TICKET_ID, id))
                    .and(TICKET_REPLIES.ID.in(chunk))
                    .execute();
            }
        });
    }

    @Override
    public void addTags(String id, Collection<String> tags, Instant now) {
        List<String> added = sortedValues(TICKET_TAGS.TAG, tags);
        if (added.isEmpty()) {
            return;
        }
        String ticketId = TextLimits.require(TICKET_TAGS.TICKET_ID, id);
        unitOfWork.write(() -> {
            touch(ticketId, now);
            insertTags(ticketId, added);
        });
    }

    @Override
    public void removeTags(String id, Collection<String> tags, Instant now) {
        List<String> removed = ColumnLookups.matchable(TICKET_TAGS.TAG, tags);
        if (removed.isEmpty()) {
            return;
        }
        unitOfWork.write(() -> {
            touch(id, now);
            for (List<String> chunk : InClauseChunks.of(removed)) {
                dsl.deleteFrom(TICKET_TAGS)
                    .where(ColumnLookups.matches(TICKET_TAGS.TICKET_ID, id))
                    .and(TICKET_TAGS.TAG.in(chunk))
                    .execute();
            }
        });
    }

    @Override
    public void retireTags(Map<String, String> renamed, Collection<String> removed) {
        Map<String, String> replacements = new TreeMap<>();
        renamed.forEach((from, to) -> {
            if (TextLimits.canMatch(TICKET_TAGS.TAG, from)) {
                replacements.put(TextLimits.require(TICKET_TAGS.TAG, from), TextLimits.require(TICKET_TAGS.TAG, to));
            }
        });
        List<String> retired = ColumnLookups.matchable(TICKET_TAGS.TAG,
            Stream.concat(replacements.keySet().stream(), removed.stream()).toList());
        if (retired.isEmpty()) {
            return;
        }
        unitOfWork.write(() -> {
            Map<String, List<String>> taggedByNewName = new TreeMap<>();
            replacements.forEach((from, to) -> taggedByNewName.put(to, ticketsTagged(from)));
            for (List<String> chunk : InClauseChunks.of(retired)) {
                dsl.deleteFrom(TICKET_TAGS).where(TICKET_TAGS.TAG.in(chunk)).execute();
            }
            taggedByNewName.forEach(this::tagAll);
        });
    }

    private void tagAll(String tag, List<String> ticketIds) {
        Set<String> alreadyTagged = new HashSet<>(ticketsTagged(tag));
        List<String> untagged = ticketIds.stream().filter(ticketId -> !alreadyTagged.contains(ticketId)).toList();
        for (List<String> chunk : InClauseChunks.of(untagged)) {
            dsl.insertInto(TICKET_TAGS, TICKET_TAGS.TICKET_ID, TICKET_TAGS.TAG)
                .valuesOfRows(chunk.stream().map(ticketId -> DSL.row(ticketId, tag)).toList())
                .execute();
        }
    }

    private List<String> ticketsTagged(String tag) {
        return dsl.select(TICKET_TAGS.TICKET_ID)
            .from(TICKET_TAGS)
            .where(TICKET_TAGS.TAG.eq(tag))
            .orderBy(TICKET_TAGS.TICKET_ID)
            .fetch(TICKET_TAGS.TICKET_ID);
    }

    @Override
    public void replaceAssignees(String id, Collection<String> assignees, Instant now) {
        String ticketId = TextLimits.require(TICKET_ASSIGNEES.TICKET_ID, id);
        List<String> replacement = assigneeKeys(assignees);
        unitOfWork.write(() -> {
            touch(ticketId, now);
            dsl.deleteFrom(TICKET_ASSIGNEES).where(TICKET_ASSIGNEES.TICKET_ID.eq(ticketId)).execute();
            insertAssignees(ticketId, replacement);
        });
    }

    @Override
    public void lock(Collection<String> ids) {
        childRows.lockRows(TICKETS, TICKETS.ID, ticketKeys(ids));
    }

    @Override
    public boolean addAssignee(String id, String assignee, Instant now) {
        String ticketId = TextLimits.require(TICKET_ASSIGNEES.TICKET_ID, id);
        String name = TextLimits.require(TICKET_ASSIGNEES.ASSIGNEE, StaffNameKey.of(assignee));
        return unitOfWork.write(() -> {
            childRows.lockRow(TICKETS, TICKETS.ID, ticketId);
            List<String> assigned = assignees(List.of(ticketId)).getOrDefault(ticketId, List.of());
            if (assigned.contains(name)) {
                return false;
            }
            TicketAssigneeUtil.requireAtMostMaximum(assigned.size() + 1);
            insertAssignees(ticketId, List.of(name));
            touch(ticketId, now);
            return true;
        });
    }

    @Override
    public boolean removeAssignee(String id, String assignee, Instant now) {
        return unitOfWork.write(() -> {
            childRows.lockRow(TICKETS, TICKETS.ID, id);
            boolean removed = dsl.deleteFrom(TICKET_ASSIGNEES)
                .where(ColumnLookups.matches(TICKET_ASSIGNEES.TICKET_ID, id))
                .and(ColumnLookups.matches(TICKET_ASSIGNEES.ASSIGNEE, StaffNameKey.of(assignee)))
                .execute() > 0;
            if (removed) {
                touch(id, now);
            }
            return removed;
        });
    }

    @Override
    public void renameAssignees(Map<String, String> newNameByOldName) {
        Map<String, String> renamed = new TreeMap<>();
        newNameByOldName.forEach((oldName, newName) -> {
            String oldKey = StaffNameKey.of(oldName);
            String newKey = StaffNameKey.of(newName);
            if (!oldKey.equals(newKey) && TextLimits.canMatch(TICKET_ASSIGNEES.ASSIGNEE, oldKey)) {
                renamed.put(TextLimits.require(TICKET_ASSIGNEES.ASSIGNEE, oldKey),
                    TextLimits.require(TICKET_ASSIGNEES.ASSIGNEE, newKey));
            }
        });
        unitOfWork.write(() -> {
            for (List<String> ticketIds : lockTicketsAssignedTo(renamed.keySet())) {
                for (TicketAssigneesRecord row : removeAssigned(ticketIds, renamed.keySet())) {
                    insertAssignees(row.getTicketId(), List.of(renamed.getOrDefault(row.getAssignee(), row.getAssignee())));
                }
            }
        });
    }

    @Override
    public void releaseAssignee(String assignee) {
        List<String> names = ColumnLookups.matchable(TICKET_ASSIGNEES.ASSIGNEE, List.of(StaffNameKey.of(assignee)));
        unitOfWork.write(() -> {
            for (List<String> ticketIds : lockTicketsAssignedTo(names)) {
                removeAssigned(ticketIds, names);
            }
        });
    }

    private List<List<String>> lockTicketsAssignedTo(Collection<String> names) {
        Set<String> ticketIds = new TreeSet<>(InClauseChunks.<String, String>collect(names, chunk -> dsl
            .selectDistinct(TICKET_ASSIGNEES.TICKET_ID)
            .from(TICKET_ASSIGNEES)
            .where(TICKET_ASSIGNEES.ASSIGNEE.in(chunk))
            .fetch(TICKET_ASSIGNEES.TICKET_ID)));
        childRows.lockRows(TICKETS, TICKETS.ID, ticketIds);
        return InClauseChunks.of(ticketIds);
    }

    private List<TicketAssigneesRecord> removeAssigned(List<String> ticketIds, Collection<String> names) {
        List<TicketAssigneesRecord> assigned = InClauseChunks.<String, TicketAssigneesRecord>collect(names, chunk -> dsl
            .selectFrom(TICKET_ASSIGNEES)
            .where(TICKET_ASSIGNEES.TICKET_ID.in(ticketIds))
            .and(TICKET_ASSIGNEES.ASSIGNEE.in(chunk))
            .orderBy(TICKET_ASSIGNEES.TICKET_ID, TICKET_ASSIGNEES.ASSIGNEE)
            .fetch());
        for (List<String> chunk : InClauseChunks.<String>of(names)) {
            dsl.deleteFrom(TICKET_ASSIGNEES)
                .where(TICKET_ASSIGNEES.TICKET_ID.in(ticketIds))
                .and(TICKET_ASSIGNEES.ASSIGNEE.in(chunk))
                .execute();
        }
        return assigned;
    }

    @Override
    public boolean isAssignee(String name) {
        return dsl.fetchExists(TICKET_ASSIGNEES, ColumnLookups.matches(TICKET_ASSIGNEES.ASSIGNEE, StaffNameKey.of(name)));
    }

    @Override
    public void updateHeader(String id, int expectedVersion, TicketHeaderPatch patch) {
        Map<Field<?>, Object> changes = rows.changes(patch);
        Set<String> mentioned = StorageKeyMentions.in(Stream.of(TICKETS.SUBJECT, TICKETS.FORM_DATA_JSON, TICKETS.DATA_JSON)
            .map(changes::get)
            .filter(String.class::isInstance)
            .map(String.class::cast));
        unitOfWork.write(() -> {
            int updated = dsl.update(TICKETS)
                .set(changes)
                .set(TICKETS.VERSION, TICKETS.VERSION.plus(1))
                .where(ColumnLookups.matches(TICKETS.ID, id))
                .and(TICKETS.VERSION.eq(expectedVersion))
                .execute();
            if (updated == 0) {
                throw new ConcurrentUpdateException("Ticket " + id + " changed after version " + expectedVersion + " was read");
            }
            fileReferences.record(childRows, id, patch.updatedAt(), mentioned);
        });
    }

    @Override
    public long deleteDrafts(Instant updatedBefore, int batchSize) {
        Condition abandoned = TicketSearchStatus.UNFINISHED.condition().and(TICKETS.UPDATED_AT.lt(updatedBefore));
        return unitOfWork.write(() -> {
            List<String> oldest = dsl.select(TICKETS.ID)
                .from(TICKETS)
                .where(abandoned)
                .orderBy(TICKETS.UPDATED_AT, TICKETS.ID)
                .limit(batchSize)
                .fetch(TICKETS.ID);
            return (long) InClauseChunks.<String>sum(oldest, chunk -> dsl.deleteFrom(TICKETS)
                .where(TICKETS.ID.in(chunk))
                .and(abandoned)
                .execute());
        });
    }

    @Override
    public Map<String, TicketReply> firstReplies(Collection<String> ticketIds) {
        return namedReplies(edgeReplies(ticketKeys(ticketIds), seq -> DSL.min(seq)));
    }

    private Map<String, TicketReply> namedReplies(List<TicketRepliesRecord> found) {
        StaffNames staffNames = staffNames(found.stream().map(TicketRepliesRecord::getAuthorId));
        Map<String, TicketReply> named = new LinkedHashMap<>();
        found.forEach(row -> named.put(row.getTicketId(), rows.reply(row, staffNames)));
        return named;
    }

    private StaffNames staffNames(Stream<@Nullable String> staffIds) {
        return StaffNames.read(dsl, staffIds);
    }

    @Override
    public Optional<ThreadSize> lockThreadSize(String id) {
        if (!TextLimits.canMatch(TICKETS.ID, id)) {
            return Optional.empty();
        }
        childRows.lockRow(TICKETS, TICKETS.ID, id);
        return dsl.select(TICKETS.REPLY_COUNT, TICKETS.STATUS, TICKETS.IS_LOCKED)
            .from(TICKETS)
            .where(ColumnLookups.matches(TICKETS.ID, id))
            .fetchOptional()
            .map(header -> new ThreadSize(header.value1(), TicketStatus.fromStored(header.value2()), header.value3(),
                replyCharacters(id, false),
                replyCharacters(id, true) + characters(TICKET_NOTES, TICKET_NOTES.BODY, TICKET_NOTES.ATTACHMENTS_JSON,
                    TICKET_NOTES.TICKET_ID.eq(id))));
    }

    private int replyCharacters(String ticketId, boolean staff) {
        return characters(TICKET_REPLIES, TICKET_REPLIES.CONTENT, TICKET_REPLIES.ATTACHMENTS_JSON,
            TICKET_REPLIES.TICKET_ID.eq(ticketId).and(TICKET_REPLIES.IS_STAFF.eq(staff)));
    }

    private int characters(Table<?> table, Field<String> text, Field<String> attachments, Condition counted) {
        Field<Integer> total = DSL.coalesce(DSL.sum(DSL.coalesce(DSL.charLength(text), 0)
            .plus(DSL.coalesce(DSL.charLength(attachments), 0))), DSL.inline(0)).cast(Integer.class);
        return dsl.select(total).from(table).where(counted).fetchSingle().value1();
    }

    @Override
    public int storedCharacters(TicketReply reply) {
        return rows.storedCharacters(reply);
    }

    @Override
    public int storedCharacters(TicketNote note) {
        return rows.storedCharacters(note);
    }

    private List<TicketsRecord> involving(List<Field<?>> fields, String playerUuid, Condition filter, int limit) {
        Map<String, TicketsRecord> found = new LinkedHashMap<>();
        for (TableField<TicketsRecord, String> role : List.of(TICKETS.CREATOR_UUID, TICKETS.REPORTED_PLAYER_UUID)) {
            dsl.select(fields).from(TICKETS)
                .where(isPlayer(role, playerUuid))
                .and(filter)
                .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
                .limit(limit)
                .fetchInto(TICKETS)
                .forEach(ticket -> found.put(ticket.getId(), ticket));
        }
        return found.values().stream().sorted(CREATED_FIRST.reversed()).limit(limit).toList();
    }

    private static Condition activeWithReplies() {
        return SubmittedTickets.submitted().and(TICKETS.REPLY_COUNT.gt(0));
    }

    private static List<SortField<?>> order(TicketSortOption sort) {
        return switch (sort) {
            case NEWEST -> List.of(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc());
            case OLDEST -> List.of(TICKETS.CREATED_AT.asc(), TICKETS.ID.asc());
            case RECENTLY_UPDATED -> List.of(TICKETS.UPDATED_AT.desc(), TICKETS.ID.desc());
            case LEAST_RECENTLY_UPDATED -> List.of(TICKETS.UPDATED_AT.asc(), TICKETS.ID.asc());
        };
    }

    private List<Ticket> threads(List<TicketsRecord> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        List<String> ids = found.stream().map(TicketsRecord::getId).toList();
        Map<String, List<String>> tags = tags(ids);
        Map<String, List<String>> assignees = assignees(ids);
        List<TicketRepliesRecord> replyRows = InClauseChunks.collect(ids, chunk -> dsl.selectFrom(TICKET_REPLIES)
            .where(TICKET_REPLIES.TICKET_ID.in(chunk))
            .orderBy(TICKET_REPLIES.TICKET_ID, TICKET_REPLIES.SEQ)
            .fetch());
        Map<String, List<TicketRepliesRecord>> replies = replyRows.stream().collect(groupingBy(TicketRepliesRecord::getTicketId));
        List<TicketNotesRecord> noteRows = InClauseChunks.collect(ids, chunk -> dsl.selectFrom(TICKET_NOTES)
            .where(TICKET_NOTES.TICKET_ID.in(chunk))
            .orderBy(TICKET_NOTES.TICKET_ID, TICKET_NOTES.SEQ)
            .fetch());
        Map<String, List<TicketNotesRecord>> notes = noteRows.stream().collect(groupingBy(TicketNotesRecord::getTicketId));
        StaffNames staffNames = staffNames(Stream.concat(replyRows.stream().map(TicketRepliesRecord::getAuthorId),
            noteRows.stream().map(TicketNotesRecord::getIssuerId)));
        return found.stream()
            .map(row -> rows.ticket(row,
                tags.getOrDefault(row.getId(), List.of()),
                assignees.getOrDefault(row.getId(), List.of()),
                replies.getOrDefault(row.getId(), List.of()),
                notes.getOrDefault(row.getId(), List.of()),
                staffNames))
            .toList();
    }

    private List<Ticket> listed(List<TicketsRecord> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        List<String> ids = found.stream().map(TicketsRecord::getId).toList();
        Map<String, List<String>> tags = tags(ids);
        Map<String, List<String>> assignees = assignees(ids);
        return found.stream()
            .map(row -> rows.ticket(row,
                tags.getOrDefault(row.getId(), List.of()),
                assignees.getOrDefault(row.getId(), List.of()),
                List.of(),
                List.of(),
                StaffNames.NONE))
            .toList();
    }

    private List<ListedTicket> withDigests(List<TicketsRecord> found) {
        List<Ticket> tickets = listed(found);
        Map<String, ThreadDigest> digests = digests(tickets.stream().map(Ticket::getId).toList());
        return tickets.stream()
            .map(ticket -> new ListedTicket(ticket, digests.getOrDefault(ticket.getId(), ThreadDigest.EMPTY)))
            .toList();
    }

    private Map<String, ThreadDigest> digests(List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Field<Integer> visible = DSL.count();
        Field<Integer> fromStaff = DSL.count().filterWhere(TICKET_REPLIES.IS_STAFF.isTrue());
        Map<String, TicketReply> first = firstReplies(ids);
        Map<String, ThreadDigest> digests = new LinkedHashMap<>();
        InClauseChunks.collect(ids, chunk -> dsl.select(TICKET_REPLIES.TICKET_ID, visible, fromStaff)
                .from(TICKET_REPLIES)
                .where(TICKET_REPLIES.TICKET_ID.in(chunk))
                .groupBy(TICKET_REPLIES.TICKET_ID)
                .fetch())
            .forEach(row -> digests.put(row.value1(),
                new ThreadDigest(row.value2(), row.value3() > 0, first.get(row.value1()))));
        return digests;
    }

    private List<TicketSummary> summaries(List<TicketsRecord> found) {
        return summaries(found, edgeReplies(found.stream().map(TicketsRecord::getId).toList(), seq -> DSL.max(seq)).stream()
            .collect(toMap(TicketRepliesRecord::getTicketId, Function.identity())));
    }

    private List<TicketSummary> summaries(List<TicketsRecord> found, Map<String, TicketRepliesRecord> lastReplies) {
        List<String> ids = found.stream().map(TicketsRecord::getId).toList();
        Map<String, List<String>> tags = tags(ids);
        Map<String, List<String>> assignees = assignees(ids);
        StaffNames staffNames = staffNames(lastReplies.values().stream().map(TicketRepliesRecord::getAuthorId));
        return found.stream()
            .map(row -> rows.summary(row,
                tags.getOrDefault(row.getId(), List.of()),
                assignees.getOrDefault(row.getId(), List.of()),
                lastReplies.get(row.getId()),
                staffNames))
            .toList();
    }

    private List<TicketRepliesRecord> edgeReplies(List<String> ticketIds, Function<Field<Integer>, Field<Integer>> edge) {
        TicketReplies thread = TICKET_REPLIES.as("thread");
        return InClauseChunks.collect(ticketIds, chunk -> dsl.selectFrom(TICKET_REPLIES)
            .where(TICKET_REPLIES.TICKET_ID.in(chunk))
            .and(TICKET_REPLIES.SEQ.eq(DSL.select(edge.apply(thread.SEQ))
                .from(thread)
                .where(thread.TICKET_ID.eq(TICKET_REPLIES.TICKET_ID))))
            .fetch());
    }

    private Map<String, List<String>> tags(List<String> ids) {
        List<TicketTagsRecord> found = InClauseChunks.collect(ids, chunk -> dsl.selectFrom(TICKET_TAGS)
            .where(TICKET_TAGS.TICKET_ID.in(chunk))
            .orderBy(TICKET_TAGS.TICKET_ID, TICKET_TAGS.TAG)
            .fetch());
        return found.stream()
            .collect(groupingBy(TicketTagsRecord::getTicketId, mapping(TicketTagsRecord::getTag, toList())));
    }

    private Map<String, List<String>> assignees(List<String> ids) {
        List<TicketAssigneesRecord> found = InClauseChunks.collect(ids, chunk -> dsl.selectFrom(TICKET_ASSIGNEES)
            .where(TICKET_ASSIGNEES.TICKET_ID.in(chunk))
            .orderBy(TICKET_ASSIGNEES.TICKET_ID, TICKET_ASSIGNEES.ASSIGNEE)
            .fetch());
        return found.stream()
            .collect(groupingBy(TicketAssigneesRecord::getTicketId, mapping(TicketAssigneesRecord::getAssignee, toList())));
    }

    private void insertTags(String ticketId, List<String> tags) {
        for (String tag : tags) {
            TicketTagsRecord row = new TicketTagsRecord();
            row.setTicketId(ticketId);
            row.setTag(tag);
            insertIfAbsent.onPrimaryKey(TICKET_TAGS).insert(row);
        }
    }

    private void insertAssignees(String ticketId, List<String> assignees) {
        for (String assignee : assignees) {
            TicketAssigneesRecord row = new TicketAssigneesRecord();
            row.setTicketId(ticketId);
            row.setAssignee(assignee);
            insertIfAbsent.onPrimaryKey(TICKET_ASSIGNEES).insert(row);
        }
    }

    private void touch(String ticketId, Instant now) {
        dsl.update(TICKETS).set(TICKETS.UPDATED_AT, now).where(ColumnLookups.matches(TICKETS.ID, ticketId)).execute();
    }

    private static Condition isPlayer(TableField<?, String> field, String uuid) {
        return ColumnLookups.matches(field, UuidUtils.normalize(uuid));
    }

    private static List<String> ticketKeys(Collection<String> ids) {
        return ColumnLookups.matchable(TICKETS.ID, ids);
    }

    private static List<String> assigneeKeys(@Nullable Collection<String> assignees) {
        return sortedValues(TICKET_ASSIGNEES.ASSIGNEE,
            assignees == null ? null : assignees.stream().filter(Objects::nonNull).map(StaffNameKey::of).toList());
    }

    private static List<String> sortedValues(TableField<?, String> field, @Nullable Collection<String> values) {
        if (values == null) {
            return List.of();
        }
        Stream<String> bound = values.stream()
            .filter(value -> value != null && !value.isBlank())
            .map(value -> TextLimits.require(field, value));
        return List.copyOf(bound.collect(toCollection(TreeSet::new)));
    }
}
