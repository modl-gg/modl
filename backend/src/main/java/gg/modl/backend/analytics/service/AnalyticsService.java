package gg.modl.backend.analytics.service;

import gg.modl.backend.analytics.repository.AnalyticsRepository;
import gg.modl.backend.analytics.repository.CategoryResolution;
import gg.modl.backend.analytics.repository.PlayerActivity;
import gg.modl.backend.analytics.repository.PunishmentBreakdown;
import gg.modl.backend.analytics.repository.TimeBucketCount;
import gg.modl.backend.player.repository.IssuerCount;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AnalyticsService {
    private static final double MILLIS_PER_HOUR = 1000.0 * 60 * 60;
    private static final int TOP_ISSUERS = 20;
    private static final String OTHER = "Other";
    private static final String UNRECOGNISED_STATUS = "other";

    private final AnalyticsRepository analyticsRepository;
    private final PunishmentRepository punishmentRepository;
    private final PunishmentTypeService punishmentTypeService;
    private final IssuerNameResolver issuerNameResolver;
    private final Clock clock;

    private final ReportResultCache<TicketAnalytics> ticketAnalyticsCache = new ReportResultCache<>();
    private final ReportResultCache<PunishmentAnalytics> punishmentAnalyticsCache = new ReportResultCache<>();
    private final ReportResultCache<PlayerActivitySummary> playerActivityCache = new ReportResultCache<>();

    public TicketAnalytics getTicketAnalytics(Server server, String period) {
        ReportPeriod reportPeriod = ReportPeriod.parse(period);
        return ticketAnalyticsCache.get(reportPeriod, () -> computeTicketAnalytics(reportPeriod));
    }

    private TicketAnalytics computeTicketAnalytics(ReportPeriod period) {
        Instant start = period.startingBefore(clock.instant());
        List<TicketAnalytics.StatusCount> byStatus = analyticsRepository.countTicketsByStatus(start)
            .entrySet().stream()
            .map(entry -> new TicketAnalytics.StatusCount(statusId(entry.getKey()), Math.toIntExact(entry.getValue())))
            .toList();
        List<TicketAnalytics.CategoryCount> byCategory = analyticsRepository.countTicketsByCategory(start)
            .entrySet().stream()
            .map(entry -> new TicketAnalytics.CategoryCount(categoryName(entry.getKey()), Math.toIntExact(entry.getValue())))
            .toList();
        List<TicketAnalytics.DailyTicket> daily = analyticsRepository.countTicketsByDay(start).stream()
            .map(bucket -> new TicketAnalytics.DailyTicket(dateOf(bucket), countOf(bucket)))
            .toList();
        List<CategoryResolution> resolutions = analyticsRepository.averageResolutionByCategory(start);
        List<TicketAnalytics.CategoryResolutionTime> resolution = resolutions.stream()
            .map(entry -> new TicketAnalytics.CategoryResolutionTime(
                categoryName(entry.category()), entry.averageMillis() / MILLIS_PER_HOUR))
            .toList();
        return new TicketAnalytics(byStatus, byCategory, resolution, daily, overallResolutionHours(resolutions));
    }

    private static double overallResolutionHours(List<CategoryResolution> resolutions) {
        long closed = resolutions.stream().mapToLong(CategoryResolution::closedTickets).sum();
        if (closed == 0) {
            return 0;
        }
        double totalMillis = resolutions.stream()
            .mapToDouble(entry -> entry.averageMillis() * entry.closedTickets())
            .sum();
        return totalMillis / closed / MILLIS_PER_HOUR;
    }

    private static String categoryName(String category) {
        return TicketCategory.find(category).map(TicketCategory::getDisplayName).orElse(OTHER);
    }

    private static String statusId(String status) {
        return TicketStatus.find(status).map(TicketStatus::getId).orElse(UNRECOGNISED_STATUS);
    }

    public PunishmentAnalytics getPunishmentAnalytics(Server server, String period) {
        ReportPeriod reportPeriod = ReportPeriod.parse(period);
        return punishmentAnalyticsCache.get(reportPeriod, () -> computePunishmentAnalytics(server, reportPeriod));
    }

    private PunishmentAnalytics computePunishmentAnalytics(Server server, ReportPeriod period) {
        Instant start = period.startingBefore(clock.instant());
        PunishmentBreakdown breakdown = analyticsRepository.loadPunishmentBreakdown(start);
        List<PunishmentAnalytics.TypeCount> byType = breakdown.byTypeOrdinal().entrySet().stream()
            .map(entry -> new PunishmentAnalytics.TypeCount(
                punishmentTypeService.getPunishmentTypeName(server, entry.getKey()), Math.toIntExact(entry.getValue())))
            .sorted(Comparator.comparingInt(PunishmentAnalytics.TypeCount::count).reversed())
            .toList();
        List<PunishmentAnalytics.DailyPunishment> daily = breakdown.daily().stream()
            .map(bucket -> new PunishmentAnalytics.DailyPunishment(dateOf(bucket), countOf(bucket)))
            .toList();
        return new PunishmentAnalytics(byType, daily, topIssuers(server, punishmentRepository.countByIssuer(start)));
    }

    private List<PunishmentAnalytics.StaffPunishment> topIssuers(Server server, List<IssuerCount> counts) {
        Set<String> staffIds = counts.stream()
            .map(IssuerCount::issuerId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        return PunishmentIssuers.top(counts, issuerNameResolver.batchResolve(staffIds, server), TOP_ISSUERS);
    }

    public PlayerActivitySummary getPlayerActivityAnalytics(Server server, String period) {
        ReportPeriod reportPeriod = ReportPeriod.parse(period);
        return playerActivityCache.get(reportPeriod, () -> computePlayerActivity(reportPeriod));
    }

    private PlayerActivitySummary computePlayerActivity(ReportPeriod period) {
        PlayerActivity activity = analyticsRepository.loadPlayerActivity(period.startingBefore(clock.instant()));
        List<PlayerActivitySummary.DailyCount> newPlayers = activity.newPlayers().stream()
            .map(bucket -> new PlayerActivitySummary.DailyCount(dateOf(bucket), countOf(bucket)))
            .toList();
        List<PlayerActivitySummary.CountryCount> byCountry = activity.byCountry().entrySet().stream()
            .map(entry -> new PlayerActivitySummary.CountryCount(entry.getKey(), Math.toIntExact(entry.getValue())))
            .toList();
        return new PlayerActivitySummary(newPlayers, byCountry, new PlayerActivitySummary.SuspiciousActivity(
            Math.toIntExact(activity.vpn().yes()), Math.toIntExact(activity.vpn().no()),
            Math.toIntExact(activity.vpn().unknown()), Math.toIntExact(activity.hostingCount())));
    }

    private static String dateOf(TimeBucketCount bucket) {
        return LocalDate.ofInstant(bucket.bucketStart(), ZoneOffset.UTC).toString();
    }

    private static int countOf(TimeBucketCount bucket) {
        return Math.toIntExact(bucket.count());
    }
}
