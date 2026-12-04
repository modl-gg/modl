package gg.modl.backend.dashboard.service;

import gg.modl.backend.analytics.service.PercentChange;
import gg.modl.backend.analytics.service.ReportPeriod;
import gg.modl.backend.dashboard.dto.response.DashboardMetricsResponse;
import gg.modl.backend.dashboard.dto.response.MinecraftDashboardStatsResponse;
import gg.modl.backend.dashboard.dto.response.RecentPunishmentResponse;
import gg.modl.backend.dashboard.dto.response.RecentTicketResponse;
import gg.modl.backend.dashboard.repository.DashboardRepository;
import gg.modl.backend.infrastructure.util.DateRangeUtil;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentPhase;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentMapper;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffService;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private static final ReportPeriod RECENT_PUNISHMENT_WINDOW = new ReportPeriod(7);
    private static final int MAX_RECENT_TICKETS_LIMIT = 20;
    private static final int MAX_RECENT_PUNISHMENTS_LIMIT = 20;
    private static final String NO_SUBJECT = "No Subject";
    private static final String UNKNOWN = "Unknown";

    private final DashboardRepository dashboardRepository;
    private final TicketRepository ticketRepository;
    private final PunishmentRepository punishmentRepository;
    private final StaffRepository staffRepository;
    private final StaffService staffService;
    private final PunishmentTypeService punishmentTypeService;
    private final IssuerNameResolver issuerNameResolver;
    private final DashboardFeedAccess feedAccess;
    private final Clock clock;

    public MinecraftDashboardStatsResponse getMinecraftStats(Server server) {
        Map<ResolvedCategory, Long> active = punishmentRepository.countByCategory(PunishmentPhase.ACTIVE, clock.instant());
        return new MinecraftDashboardStatsResponse(
            dashboardRepository.countUnresolvedReports(),
            dashboardRepository.countUnresolvedTickets(),
            countOnlineStaff(),
            dashboardRepository.countOnlinePlayers(),
            active.getOrDefault(ResolvedCategory.BAN, 0L),
            active.getOrDefault(ResolvedCategory.MUTE, 0L),
            active.values().stream().mapToLong(Long::longValue).sum(),
            dashboardRepository.countPlayers());
    }

    private long countOnlineStaff() {
        List<String> assignedUuids = staffRepository.findAssignedMinecraftUuids();
        return assignedUuids.isEmpty() ? 0 : dashboardRepository.countOnlineAmong(assignedUuids);
    }

    public DashboardMetricsResponse getMetrics(Server server, String period) {
        Instant now = clock.instant();
        int days = DateRangeUtil.resolveRangeDays(period);
        Instant windowStart = new ReportPeriod(days).startingBefore(now);
        Instant previousStart = new ReportPeriod(days * 2).startingBefore(now);
        return new DashboardMetricsResponse(
            dashboardRepository.countTickets(),
            dashboardRepository.countTicketsByStatus(TicketStatus.OPEN),
            dashboardRepository.countPlayers(),
            dashboardRepository.countPunishments(),
            punishmentRepository.count(PunishmentPhase.ACTIVE, now),
            staffService.countStaffIncludingSuperAdmin(server),
            PercentChange.between(
                dashboardRepository.countTicketsCreatedBetween(previousStart, windowStart),
                dashboardRepository.countTicketsCreatedAfter(windowStart)),
            PercentChange.between(
                dashboardRepository.countPlayersFirstJoinedBetween(previousStart, windowStart),
                dashboardRepository.countPlayersFirstJoinedAfter(windowStart)));
    }

    public List<RecentTicketResponse> getRecentTickets(Server server, @Nullable String staffEmail, int limit) {
        feedAccess.requireTicketFeed(server, staffEmail);
        List<TicketSummary> tickets = dashboardRepository.findRecentTickets(clampLimit(limit, MAX_RECENT_TICKETS_LIMIT));
        if (tickets.isEmpty()) {
            return List.of();
        }
        Map<String, TicketReply> firstReplies =
            ticketRepository.firstReplies(tickets.stream().map(TicketSummary::getId).toList());
        return tickets.stream()
            .map(ticket -> toRecentTicket(ticket, firstReplies.get(ticket.getId())))
            .toList();
    }

    private static RecentTicketResponse toRecentTicket(TicketSummary ticket, @Nullable TicketReply firstReply) {
        return new RecentTicketResponse(
            ticket.getId(),
            Objects.requireNonNullElse(ticket.getSubject(), NO_SUBJECT),
            firstReply != null ? firstReply.getContent() : null,
            ticket.getStatus().getId(),
            ticket.getPriority().getId(),
            ticket.getCreatedAt(),
            Objects.requireNonNullElse(ticket.getCreatorName(), UNKNOWN),
            ticket.getType().getId());
    }

    public List<RecentPunishmentResponse> getRecentPunishments(Server server, @Nullable String staffEmail, int limit) {
        feedAccess.requirePunishmentFeed(server, staffEmail);
        Instant now = clock.instant();
        List<PunishmentRecord> recent = punishmentRepository.findRecent(
            RECENT_PUNISHMENT_WINDOW.startingBefore(now), clampLimit(limit, MAX_RECENT_PUNISHMENTS_LIMIT));
        Map<String, String> staffNames = issuerNameResolver.resolveForPunishments(
            server, recent.stream().map(PunishmentRecord::punishment).toList());
        return recent.stream().map(found -> toRecentPunishment(server, found, staffNames, now)).toList();
    }

    private RecentPunishmentResponse toRecentPunishment(
        Server server, PunishmentRecord found, Map<String, String> staffNames, Instant now) {
        Punishment punishment = found.punishment();
        return new RecentPunishmentResponse(
            punishment.getId(),
            found.playerUsername(),
            found.playerMinecraftUuid(),
            punishmentTypeService.getPunishmentTypeName(server, punishment.getTypeOrdinal()),
            Objects.requireNonNullElse(punishment.data().reason(), ""),
            PunishmentMapper.issuerLabel(punishment, staffNames),
            punishment.getIssued(),
            PunishmentPhase.of(punishment, now) == PunishmentPhase.ACTIVE);
    }

    private static int clampLimit(int value, int max) {
        return Math.clamp(value, 1, max);
    }
}
