package gg.modl.backend.ticket.repository;

import java.util.List;

public record TicketSearchPage(List<TicketSummary> tickets, int page, long total, TicketCounts counts) {
    static int servedPage(int requested, long total, int limit) {
        long lastPage = Math.max((total + limit - 1) / limit, 1);
        return (int) Math.clamp(requested, 1L, lastPage);
    }
}
