package gg.modl.backend.dashboard.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqDashboardRepository implements DashboardRepository {
    private static final List<String> UNRESOLVED_STATUSES = List.of(TicketStatus.OPEN.getId(), TicketStatus.UNFINISHED.getId());
    private static final List<String> NON_REPORT_CATEGORIES =
        List.of(TicketCategory.SUPPORT.getId(), TicketCategory.BUG.getId(), TicketCategory.APPEAL.getId());

    private final DSLContext dsl;
    private final UnitOfWork unitOfWork;
    private final TicketRepository ticketRepository;

    @Override
    public long countPlayers() {
        return countInReport(PLAYERS, DSL.noCondition());
    }

    @Override
    public long countOnlinePlayers() {
        return countInReport(PLAYERS, PLAYERS.IS_ONLINE.eq(true));
    }

    @Override
    public long countOnlineAmong(Collection<String> uuids) {
        return unitOfWork.report(() -> InClauseChunks.sum(uuids,
            chunk -> dsl.fetchCount(PLAYERS, PLAYERS.MINECRAFT_UUID.in(chunk).and(PLAYERS.IS_ONLINE.eq(true)))));
    }

    @Override
    public long countPlayersFirstJoinedAfter(Instant after) {
        return countInReport(PLAYERS, PLAYERS.FIRST_JOIN_AT.ge(after));
    }

    @Override
    public long countPlayersFirstJoinedBetween(Instant from, Instant to) {
        return countInReport(PLAYERS, PLAYERS.FIRST_JOIN_AT.ge(from).and(PLAYERS.FIRST_JOIN_AT.lt(to)));
    }

    @Override
    public long countPunishments() {
        return countInReport(PUNISHMENTS, DSL.noCondition());
    }

    @Override
    public long countTickets() {
        return countInReport(TICKETS, DSL.noCondition());
    }

    @Override
    public long countTicketsByStatus(TicketStatus status) {
        return countInReport(TICKETS, TICKETS.STATUS.eq(status.getId()));
    }

    @Override
    public long countTicketsCreatedAfter(Instant after) {
        return countInReport(TICKETS, TICKETS.CREATED_AT.ge(after));
    }

    @Override
    public long countTicketsCreatedBetween(Instant from, Instant to) {
        return countInReport(TICKETS, TICKETS.CREATED_AT.ge(from).and(TICKETS.CREATED_AT.lt(to)));
    }

    @Override
    public long countUnresolvedTickets() {
        return countInReport(TICKETS, TICKETS.TYPE.in(NON_REPORT_CATEGORIES).and(TICKETS.STATUS.in(UNRESOLVED_STATUSES)));
    }

    @Override
    public long countUnresolvedReports() {
        return countInReport(TICKETS,
            TICKETS.TYPE.in(TicketCategory.reportCategoryIds()).and(TICKETS.STATUS.in(UNRESOLVED_STATUSES)));
    }

    @Override
    public List<TicketSummary> findRecentTickets(int limit) {
        List<String> ids = unitOfWork.report(() -> dsl.select(TICKETS.ID)
            .from(TICKETS)
            .where(TICKETS.STATUS.ne(TicketStatus.UNFINISHED.getId()))
            .orderBy(TICKETS.CREATED_AT.desc(), TICKETS.ID.desc())
            .limit(limit)
            .fetch(TICKETS.ID));
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, TicketSummary> summaries = ticketRepository.findSummaries(ids).stream()
            .collect(Collectors.toMap(TicketSummary::getId, Function.identity()));
        return ids.stream().map(summaries::get).filter(Objects::nonNull).toList();
    }

    private long countInReport(Table<?> table, Condition condition) {
        return unitOfWork.report(() -> (long) dsl.fetchCount(table, condition));
    }
}
