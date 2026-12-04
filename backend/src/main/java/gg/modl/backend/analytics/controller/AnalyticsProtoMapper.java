package gg.modl.backend.analytics.controller;

import static gg.modl.proto.modl.v1.PunishmentIssuerKind.PUNISHMENT_ISSUER_KIND_AUTOMATED;
import static gg.modl.proto.modl.v1.PunishmentIssuerKind.PUNISHMENT_ISSUER_KIND_CONSOLE;
import static gg.modl.proto.modl.v1.PunishmentIssuerKind.PUNISHMENT_ISSUER_KIND_STAFF;
import static gg.modl.proto.modl.v1.PunishmentIssuerKind.PUNISHMENT_ISSUER_KIND_UNKNOWN;

import gg.modl.backend.analytics.service.PlayerActivitySummary;
import gg.modl.backend.analytics.service.PunishmentAnalytics;
import gg.modl.backend.analytics.service.TicketAnalytics;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.proto.modl.v1.PlayerActivityResponse;
import gg.modl.proto.modl.v1.PunishmentAnalyticsResponse;
import gg.modl.proto.modl.v1.TicketAnalyticsResponse;

final class AnalyticsProtoMapper {

    private AnalyticsProtoMapper() {
    }

    static TicketAnalyticsResponse toTicketAnalytics(TicketAnalytics analytics) {
        TicketAnalyticsResponse.Builder builder = TicketAnalyticsResponse.newBuilder();
        analytics.byStatus().forEach(item -> builder.addByStatus(
            TicketAnalyticsResponse.StatusCount.newBuilder()
                .setStatus(item.status())
                .setCount(item.count())
                .build()));
        analytics.byCategory().forEach(item -> builder.addByCategory(
            TicketAnalyticsResponse.CategoryCount.newBuilder()
                .setCategory(item.category())
                .setCount(item.count())
                .build()));
        analytics.avgResolutionByCategory().forEach(item -> builder.addAvgResolutionByCategory(
            TicketAnalyticsResponse.CategoryResolutionTime.newBuilder()
                .setCategory(item.category())
                .setAvgHours(item.avgHours())
                .build()));
        analytics.dailyTickets().forEach(item -> builder.addDailyTickets(
            TicketAnalyticsResponse.DailyTicket.newBuilder()
                .setDate(item.date())
                .setCount(item.count())
                .build()));
        builder.setAvgResolutionHours(analytics.avgResolutionHours());
        return builder.build();
    }

    static PunishmentAnalyticsResponse toPunishmentAnalytics(PunishmentAnalytics analytics) {
        PunishmentAnalyticsResponse.Builder builder = PunishmentAnalyticsResponse.newBuilder();
        analytics.byType().forEach(item -> builder.addByType(
            PunishmentAnalyticsResponse.TypeCount.newBuilder()
                .setType(item.type())
                .setCount(item.count())
                .build()));
        analytics.dailyPunishments().forEach(item -> builder.addDailyPunishments(
            PunishmentAnalyticsResponse.DailyPunishment.newBuilder()
                .setDate(item.date())
                .setCount(item.count())
                .build()));
        analytics.byStaff().forEach(item -> builder.addByStaff(
            PunishmentAnalyticsResponse.StaffPunishment.newBuilder()
                .setUsername(item.username())
                .setCount(item.count())
                .setKind(toIssuerKind(item.kind()))
                .build()));
        return builder.build();
    }

    static PlayerActivityResponse toPlayerActivity(PlayerActivitySummary analytics) {
        PlayerActivityResponse.Builder builder = PlayerActivityResponse.newBuilder();
        analytics.newPlayersTrend().forEach(item -> builder.addNewPlayersTrend(
            PlayerActivityResponse.DailyCount.newBuilder()
                .setDate(item.date())
                .setCount(item.count())
                .build()));
        analytics.loginsByCountry().forEach(item -> builder.addLoginsByCountry(
            PlayerActivityResponse.CountryCount.newBuilder()
                .setCountry(item.country())
                .setCount(item.count())
                .build()));
        PlayerActivitySummary.SuspiciousActivity suspicious = analytics.suspiciousActivity();
        if (suspicious != null) {
            builder.setSuspiciousActivity(
                PlayerActivityResponse.SuspiciousActivity.newBuilder()
                    .setVpnYesCount(suspicious.vpnYesCount())
                    .setVpnNoCount(suspicious.vpnNoCount())
                    .setVpnUnknownCount(suspicious.vpnUnknownCount())
                    .setHostingCount(suspicious.hostingCount())
                    .build());
        }
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.PunishmentIssuerKind toIssuerKind(PunishmentIssuerKind kind) {
        return switch (kind) {
            case STAFF -> PUNISHMENT_ISSUER_KIND_STAFF;
            case CONSOLE -> PUNISHMENT_ISSUER_KIND_CONSOLE;
            case AUTOMATED -> PUNISHMENT_ISSUER_KIND_AUTOMATED;
            case UNKNOWN -> PUNISHMENT_ISSUER_KIND_UNKNOWN;
        };
    }
}
