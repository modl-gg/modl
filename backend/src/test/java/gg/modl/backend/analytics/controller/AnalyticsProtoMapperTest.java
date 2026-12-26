package gg.modl.backend.analytics.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.analytics.service.PlayerActivitySummary;
import gg.modl.backend.analytics.service.PunishmentAnalytics;
import gg.modl.backend.analytics.service.TicketAnalytics;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.proto.modl.v1.PlayerActivityResponse;
import gg.modl.proto.modl.v1.PunishmentAnalyticsResponse;
import gg.modl.proto.modl.v1.TicketAnalyticsResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalyticsProtoMapperTest {
    @Test
    void ticketAnalyticsKeepEveryListAndNumberApart() {
        TicketAnalyticsResponse mapped = AnalyticsProtoMapper.toTicketAnalytics(new TicketAnalytics(
            List.of(new TicketAnalytics.StatusCount("open", 1)),
            List.of(new TicketAnalytics.CategoryCount("bug", 2)),
            List.of(new TicketAnalytics.CategoryResolutionTime("appeal", 3.5)),
            List.of(new TicketAnalytics.DailyTicket("2026-01-04", 4)),
            6.5));

        assertThat(mapped).isEqualTo(TicketAnalyticsResponse.newBuilder()
            .addByStatus(TicketAnalyticsResponse.StatusCount.newBuilder().setStatus("open").setCount(1))
            .addByCategory(TicketAnalyticsResponse.CategoryCount.newBuilder().setCategory("bug").setCount(2))
            .addAvgResolutionByCategory(TicketAnalyticsResponse.CategoryResolutionTime.newBuilder().setCategory("appeal").setAvgHours(3.5))
            .addDailyTickets(TicketAnalyticsResponse.DailyTicket.newBuilder().setDate("2026-01-04").setCount(4))
            .setAvgResolutionHours(6.5)
            .build());
    }

    @Test
    void punishmentAnalyticsMapEveryIssuerKind() {
        List<PunishmentIssuerKind> kinds = List.of(PunishmentIssuerKind.values());

        PunishmentAnalyticsResponse mapped = AnalyticsProtoMapper.toPunishmentAnalytics(new PunishmentAnalytics(
            List.of(new PunishmentAnalytics.TypeCount("Cheating", 7)),
            List.of(new PunishmentAnalytics.DailyPunishment("2026-01-08", 8)),
            kinds.stream()
                .map(kind -> new PunishmentAnalytics.StaffPunishment(kind, "issuer " + kinds.indexOf(kind), kinds.indexOf(kind) + 10))
                .toList()));

        assertThat(mapped.getByTypeList()).containsExactly(
            PunishmentAnalyticsResponse.TypeCount.newBuilder().setType("Cheating").setCount(7).build());
        assertThat(mapped.getDailyPunishmentsList()).containsExactly(
            PunishmentAnalyticsResponse.DailyPunishment.newBuilder().setDate("2026-01-08").setCount(8).build());
        assertThat(mapped.getByStaffList())
            .extracting(staff -> staff.getKind().name())
            .containsExactlyElementsOf(kinds.stream().map(kind -> "PUNISHMENT_ISSUER_KIND_" + kind.name()).toList());
        assertThat(mapped.getByStaffList()).extracting(PunishmentAnalyticsResponse.StaffPunishment::getUsername)
            .containsExactlyElementsOf(kinds.stream().map(kind -> "issuer " + kinds.indexOf(kind)).toList());
        assertThat(mapped.getByStaffList()).extracting(PunishmentAnalyticsResponse.StaffPunishment::getCount)
            .containsExactlyElementsOf(kinds.stream().map(kind -> kinds.indexOf(kind) + 10).toList());
    }

    @Test
    void suspiciousActivityMapsEveryVpnStatusAndHostingCount() {
        PlayerActivitySummary summary = new PlayerActivitySummary(List.of(), List.of(),
            new PlayerActivitySummary.SuspiciousActivity(3, 5, 7, 2));

        PlayerActivityResponse.SuspiciousActivity mapped = AnalyticsProtoMapper.toPlayerActivity(summary).getSuspiciousActivity();

        assertThat(mapped.getVpnYesCount()).isEqualTo(3);
        assertThat(mapped.getVpnNoCount()).isEqualTo(5);
        assertThat(mapped.getVpnUnknownCount()).isEqualTo(7);
        assertThat(mapped.getHostingCount()).isEqualTo(2);
    }
}
