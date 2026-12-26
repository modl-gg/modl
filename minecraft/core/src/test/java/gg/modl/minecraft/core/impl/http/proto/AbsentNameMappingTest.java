package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.api.http.response.StaffListResponse;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.proto.modl.v1.MinecraftStaffSummaryResponse;
import gg.modl.proto.modl.v1.MinecraftTicketListItem;
import gg.modl.proto.modl.v1.ReportEntry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AbsentNameMappingTest {
    @Test
    void aStaffMemberWithoutALinkedAccountHasNoMinecraftNameAndNoLastServer() {
        StaffListResponse.StaffEntry entry = StaffRoleProtoMapper.toStaffListResponse(
                gg.modl.proto.modl.v1.StaffListResponse.newBuilder()
                        .addStaff(MinecraftStaffSummaryResponse.newBuilder().setId("staff-1").setUsername("Panel"))
                        .build()).getStaff().get(0);

        assertEquals("Panel", entry.getUsername());
        assertNull(entry.getMinecraftUuid());
        assertNull(entry.getMinecraftUsername());
        assertNull(entry.getLastServer());
    }

    @Test
    void aLinkedStaffMemberKeepsTheMinecraftName() {
        StaffListResponse.StaffEntry entry = StaffRoleProtoMapper.toStaffListResponse(
                gg.modl.proto.modl.v1.StaffListResponse.newBuilder()
                        .addStaff(MinecraftStaffSummaryResponse.newBuilder().setMinecraftUsername("Steve").setLastServer("lobby"))
                        .build()).getStaff().get(0);

        assertEquals("Steve", entry.getMinecraftUsername());
        assertEquals("lobby", entry.getLastServer());
    }

    @Test
    void aTicketWithoutAPlayerOrSubjectHasNone() {
        TicketsResponse.Ticket ticket = TicketProtoMapper.toTicketsResponse(
                gg.modl.proto.modl.v1.TicketsResponse.newBuilder()
                        .addTickets(MinecraftTicketListItem.newBuilder().setId("T-1").setType("support"))
                        .build()).getTickets().get(0);

        assertNull(ticket.getPlayerName());
        assertNull(ticket.getSubject());
        assertNull(ticket.getCategory());
    }

    @Test
    void aReportWithoutAReporterOrReportedPlayerHasNone() {
        ReportsResponse.Report report = PlayerProtoMapper.toReportsResponse(
                gg.modl.proto.modl.v1.ReportsResponse.newBuilder()
                        .addReports(ReportEntry.newBuilder().setId("R-1"))
                        .build()).getReports().get(0);

        assertNull(report.getReporterName());
        assertNull(report.getReportedPlayerName());
        assertNull(report.getReportedPlayerUuid());
    }

    @Test
    void aPunishmentOfAPlayerWithoutANameHasNone() {
        PunishmentDetailResponse detail = PunishmentProtoMapper.toDetailResponse(
                gg.modl.proto.modl.v1.PunishmentDetailResponse.newBuilder()
                        .setPunishment(gg.modl.proto.modl.v1.PunishmentDetailResponse.PunishmentDetailEntry.newBuilder().setId("BAN00001"))
                        .build());

        assertNull(detail.getPunishment().getPlayerName());
    }
}
