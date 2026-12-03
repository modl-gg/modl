package gg.modl.backend.analytics.service;

import java.util.List;

public record TicketAnalytics(
    List<StatusCount> byStatus,
    List<CategoryCount> byCategory,
    List<CategoryResolutionTime> avgResolutionByCategory,
    List<DailyTicket> dailyTickets,
    double avgResolutionHours
) {
    public record StatusCount(String status, int count) {}

    public record CategoryCount(String category, int count) {}

    public record CategoryResolutionTime(String category, double avgHours) {}

    public record DailyTicket(String date, int count) {}
}
