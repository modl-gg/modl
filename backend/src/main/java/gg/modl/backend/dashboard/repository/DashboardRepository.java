package gg.modl.backend.dashboard.repository;

import gg.modl.backend.ticket.repository.TicketSummary;
import java.util.Collection;
import java.util.List;

public interface DashboardRepository {
    long countPlayers();

    long countOnlinePlayers();

    long countOnlineAmong(Collection<String> uuids);

    long countUnresolvedTickets();

    long countUnresolvedReports();

    List<TicketSummary> findRecentTickets(int limit);
}
