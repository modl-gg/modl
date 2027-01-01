package gg.modl.backend.audit.repository;

import static gg.modl.backend.database.jooq.Tables.AUDIT_LOGS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_EVIDENCE;
import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_REPLIES;

import gg.modl.backend.analytics.repository.GroupedCounts;
import gg.modl.backend.analytics.repository.TimeBucketCount;
import gg.modl.backend.database.DerivedColumns;
import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.jooq.tables.TicketReplies;
import gg.modl.backend.database.text.ColumnLookups;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.punishment.repository.IssuerConditions;
import gg.modl.backend.punishment.repository.IssuerMatch;
import gg.modl.backend.punishment.repository.PunishmentRecord;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqStaffActivityRepository implements StaffActivityRepository {
    static final int DETAIL_LIMIT = 50;

    private static final long MINUTE_MILLIS = Duration.ofMinutes(1).toMillis();
    private static final Comparator<PunishmentRecord> NEWEST_FIRST = Comparator
        .comparing((PunishmentRecord found) -> found.punishment().getIssued())
        .thenComparing(found -> found.punishment().getId())
        .reversed();

    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;
    private final PunishmentRepository punishmentRepository;

    @Override
    public List<StaffActionSummary> summarizeLogActivityBySource(Instant startDate) {
        Field<Integer> total = DSL.count();
        return unitOfWork.report(() -> dsl
            .select(AUDIT_LOGS.SOURCE, total)
            .from(AUDIT_LOGS)
            .where(AUDIT_LOGS.ID.ge(Sequencer.floorAt(startDate)))
            .and(AUDIT_LOGS.CREATED_AT.ge(startDate))
            .and(AUDIT_LOGS.SOURCE.ne(AuditActor.system().displayName()))
            .groupBy(AUDIT_LOGS.SOURCE)
            .orderBy(total.desc(), AUDIT_LOGS.SOURCE)
            .fetch(row -> new StaffActionSummary(row.value1(), row.value2())));
    }

    @Override
    public TicketResponseCounts countTicketResponsesByStaff(Instant startDate) {
        return unitOfWork.report(() -> new TicketResponseCounts(
            GroupedCounts.byKey(dsl, TICKET_REPLIES, TICKET_REPLIES.AUTHOR_ID,
                staffRepliesSince(startDate).and(TICKET_REPLIES.AUTHOR_ID.isNotNull())),
            GroupedCounts.byKey(dsl, TICKET_REPLIES, TICKET_REPLIES.AUTHOR_NAME_LOWER,
                staffRepliesSince(startDate).and(TICKET_REPLIES.AUTHOR_ID.isNull())
                    .and(TICKET_REPLIES.AUTHOR_NAME_LOWER.isNotNull()))));
    }

    @Override
    public int averageResponseMinutesOf(String username, @Nullable String staffId, Instant startDate) {
        TicketReplies recent = TICKET_REPLIES.as("recent");
        Field<Long> waited = DSL.min(TICKET_REPLIES.CREATED_AT).coerce(Long.class)
            .minus(TICKETS.CREATED_AT.coerce(Long.class))
            .as("waited_millis");
        Table<?> firstAnswers = DSL.select(waited)
            .from(TICKET_REPLIES)
            .join(TICKETS).on(TICKETS.ID.eq(TICKET_REPLIES.TICKET_ID))
            .where(repliesOf(TICKET_REPLIES, username, staffId))
            .and(TICKET_REPLIES.TICKET_ID.in(DSL.select(recent.TICKET_ID)
                .from(recent)
                .where(repliesOf(recent, username, staffId))
                .and(recent.CREATED_AT.ge(startDate))))
            .groupBy(TICKET_REPLIES.TICKET_ID, TICKETS.CREATED_AT)
            .having(DSL.min(TICKET_REPLIES.CREATED_AT).ge(startDate))
            .asTable("first_answers");
        Field<Long> waitedMillis = DerivedColumns.of(firstAnswers, waited);
        Field<BigDecimal> wholeMinutesWaited = DSL.sum(waitedMillis.minus(waitedMillis.mod(DSL.inline(MINUTE_MILLIS))));
        return unitOfWork.report(() -> dsl.select(wholeMinutesWaited, DSL.count())
            .from(firstAnswers)
            .fetchSingle(row -> row.value1() == null
                ? 0
                : Math.toIntExact(row.value1().longValue() / (MINUTE_MILLIS * row.value2()))));
    }

    @Override
    public List<PunishmentRecord> findPunishmentDetails(Collection<String> usernames, @Nullable String staffId, Instant startDate) {
        return unitOfWork.report(() -> usernames.stream()
            .flatMap(name -> punishmentRepository
                .findRecentByIssuer(new IssuerMatch(name, staffId), startDate, DETAIL_LIMIT)
                .stream())
            .collect(Collectors.toMap(found -> found.punishment().getId(), found -> found, (first, repeated) -> first))
            .values().stream()
            .sorted(NEWEST_FIRST)
            .limit(DETAIL_LIMIT)
            .toList());
    }

    @Override
    public List<StaffTicketDetail> findTicketDetails(String username, @Nullable String staffId, Instant startDate) {
        TicketReplies earliest = TICKET_REPLIES.as("earliest");
        Field<Instant> firstReply = DSL.field(DSL.select(DSL.min(earliest.CREATED_AT))
            .from(earliest)
            .where(earliest.TICKET_ID.eq(TICKETS.ID))
            .and(repliesOf(earliest, username, staffId)));
        Field<Instant> lastReply = DSL.max(TICKET_REPLIES.CREATED_AT);
        return unitOfWork.report(() -> dsl
            .select(TICKETS.ID, TICKETS.SUBJECT, TICKETS.TYPE, TICKETS.STATUS, TICKETS.CREATED_AT,
                firstReply, lastReply)
            .from(TICKET_REPLIES)
            .join(TICKETS).on(TICKETS.ID.eq(TICKET_REPLIES.TICKET_ID))
            .where(repliedBy(username, staffId, startDate))
            .groupBy(TICKETS.ID, TICKETS.SUBJECT, TICKETS.TYPE, TICKETS.STATUS, TICKETS.CREATED_AT)
            .orderBy(lastReply.desc(), TICKETS.ID.desc())
            .limit(DETAIL_LIMIT)
            .fetch(row -> new StaffTicketDetail(row.value1(), row.value2(), TicketCategory.fromStored(row.value3()),
                TicketStatus.fromStored(row.value4()), row.value5(), row.value6(), row.value7())));
    }

    @Override
    public Map<Instant, Long> countPunishmentsByDay(Collection<String> usernames, @Nullable String staffId, Instant startDate) {
        Condition issued = issuedBy(usernames, staffId, startDate);
        return unitOfWork.report(() -> byBucketStart(GroupedCounts.byDay(dsl, PUNISHMENTS, PUNISHMENTS.ISSUED_AT, issued)));
    }

    @Override
    public Map<Instant, Long> countTicketResponsesByDay(String username, @Nullable String staffId, Instant startDate) {
        Condition replies = repliedBy(username, staffId, startDate);
        return unitOfWork.report(() -> byBucketStart(
            GroupedCounts.byDay(dsl, TICKET_REPLIES, TICKET_REPLIES.CREATED_AT, replies)));
    }

    @Override
    public Map<Integer, Long> countPunishmentsByType(Collection<String> usernames, @Nullable String staffId, Instant startDate) {
        Condition issued = issuedBy(usernames, staffId, startDate);
        return unitOfWork.report(() -> GroupedCounts.byKey(dsl, PUNISHMENTS, PUNISHMENTS.TYPE_ORDINAL, issued));
    }

    @Override
    public long countEvidenceFilesAndLinks(@Nullable String staffId, Instant startDate) {
        if (staffId == null) {
            return 0;
        }
        return unitOfWork.report(() -> dsl.fetchCount(PUNISHMENT_EVIDENCE,
            ColumnLookups.matches(PUNISHMENT_EVIDENCE.UPLOADED_BY_ID, staffId)
                .and(PUNISHMENT_EVIDENCE.UPLOADED_AT.ge(startDate))
                .and(PUNISHMENT_EVIDENCE.URL.isNotNull())));
    }

    private static Map<Instant, Long> byBucketStart(List<TimeBucketCount> buckets) {
        Map<Instant, Long> counts = new LinkedHashMap<>();
        buckets.forEach(bucket -> counts.put(bucket.bucketStart(), bucket.count()));
        return counts;
    }

    private static Condition issuedBy(Collection<String> usernames, @Nullable String staffId, Instant startDate) {
        return PUNISHMENTS.ISSUED_AT.ge(startDate).and(IssuerConditions.issuedByStaff(usernames, staffId));
    }

    private static Condition repliedBy(String username, @Nullable String staffId, Instant startDate) {
        return repliesOf(TICKET_REPLIES, username, staffId).and(TICKET_REPLIES.CREATED_AT.ge(startDate));
    }

    private static Condition repliesOf(TicketReplies replies, String username, @Nullable String staffId) {
        Condition byName = ColumnLookups.matches(replies.AUTHOR_NAME_LOWER, StaffNameKey.of(username));
        return staffReplies(replies).and(staffId == null
            ? byName
            : ColumnLookups.matches(replies.AUTHOR_ID, staffId).or(replies.AUTHOR_ID.isNull().and(byName)));
    }

    private static Condition staffRepliesSince(Instant startDate) {
        return staffReplies(TICKET_REPLIES).and(TICKET_REPLIES.CREATED_AT.ge(startDate));
    }

    private static Condition staffReplies(TicketReplies replies) {
        return replies.IS_STAFF.eq(true).and(replies.TYPE.isNull().or(replies.TYPE.ne(TicketMessages.SYSTEM_TYPE)));
    }
}
