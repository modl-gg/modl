package gg.modl.backend.dashboard.repository;

import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static gg.modl.backend.database.jooq.Tables.TICKETS;

import gg.modl.backend.database.InClauseChunks;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.SubmittedTickets;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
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
    public long countUnresolvedTickets() {
        return countUnresolved(TicketCategory.nonReportCategoryIds());
    }

    @Override
    public long countUnresolvedReports() {
        return countUnresolved(TicketCategory.reportCategoryIds());
    }

    @Override
    public List<TicketSummary> findRecentTickets(int limit) {
        List<String> ids = unitOfWork.report(() -> dsl.select(TICKETS.ID)
            .from(TICKETS)
            .where(SubmittedTickets.submitted())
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

    private long countUnresolved(Collection<String> categoryIds) {
        return countInReport(TICKETS, TICKETS.TYPE.in(categoryIds).and(TICKETS.STATUS.eq(TicketStatus.OPEN.getId())));
    }

    private long countInReport(Table<?> table, Condition condition) {
        return unitOfWork.report(() -> (long) dsl.fetchCount(table, condition));
    }
}
