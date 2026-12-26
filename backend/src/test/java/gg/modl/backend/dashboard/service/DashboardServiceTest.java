package gg.modl.backend.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.dashboard.dto.response.MinecraftDashboardStatsResponse;
import gg.modl.backend.dashboard.dto.response.RecentPunishmentResponse;
import gg.modl.backend.dashboard.dto.response.RecentTicketResponse;
import gg.modl.backend.dashboard.repository.DashboardRepository;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentPhase;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.RoleAuthorization.PerformerAuthority;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashboardServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-15T00:00:00Z");
    private static final Instant WEEK_AGO = NOW.minus(Duration.ofDays(7));
    private static final String OWNER_EMAIL = "admin@example.com";
    private static final String STAFF_EMAIL = "helper@example.com";
    private static final String STAFF_ROLE = "helper";

    private final Server server = TestServers.server("Demo", OWNER_EMAIL);
    private final DashboardRepository dashboard = mock(DashboardRepository.class);
    private final PunishmentRepository punishments = mock(PunishmentRepository.class);
    private final StaffRepository staffRepository = mock(StaffRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final IssuerNameResolver issuers = mock(IssuerNameResolver.class);
    private final RoleAuthorization roles = mock(RoleAuthorization.class);
    private final PermissionService permissions = mock(PermissionService.class);
    private final DashboardService service = new DashboardService(dashboard, tickets, punishments,
        staffRepository, types, issuers, new DashboardFeedAccess(roles, permissions),
        Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void minecraftStatsCountByStoredCategorySoDeletedTypesStillCount() {
        when(punishments.countByCategory(PunishmentPhase.ACTIVE, NOW)).thenReturn(Map.of(
            ResolvedCategory.BAN, 3L, ResolvedCategory.MUTE, 2L, ResolvedCategory.NONE, 1L));
        when(dashboard.countUnresolvedReports()).thenReturn(4L);
        when(dashboard.countUnresolvedTickets()).thenReturn(5L);
        when(dashboard.countOnlinePlayers()).thenReturn(12L);
        when(dashboard.countPlayers()).thenReturn(50L);
        when(staffRepository.findAssignedMinecraftUuids()).thenReturn(List.of("uuid-1", "uuid-2"));
        when(dashboard.countOnlineAmong(List.of("uuid-1", "uuid-2"))).thenReturn(2L);

        assertThat(service.getMinecraftStats(server))
            .isEqualTo(new MinecraftDashboardStatsResponse(4, 5, 2, 12, 3, 2, 6, 50));
        verifyNoInteractions(types);
    }

    @Test
    void recentPunishmentsResolveTheIssuerAndTheDeletedTypeNameAndAreActiveOnlyOnceStarted() {
        Punishment punishment = new Punishment();
        punishment.setId("BAN00001");
        punishment.setTypeOrdinal(18);
        punishment.setIssuerId("k7m2qz9xv4b8c1d3");
        punishment.setIssuerKind(PunishmentIssuerKind.STAFF);
        punishment.setIssued(NOW);
        punishment.setStarted(NOW);
        Punishment waiting = new Punishment();
        waiting.setId("BAN00002");
        waiting.setTypeOrdinal(18);
        waiting.setIssued(NOW);
        when(punishments.findRecent(WEEK_AGO, 10)).thenReturn(List.of(
            new PunishmentRecord("internal", "uuid", "Target", punishment, 0),
            new PunishmentRecord("internal", "uuid", "Target", waiting, 0)));
        when(issuers.resolveForPunishments(eq(server), argThat(listed -> listed.stream()
            .anyMatch(candidate -> "k7m2qz9xv4b8c1d3".equals(candidate.getIssuerId())))))
            .thenReturn(Map.of("k7m2qz9xv4b8c1d3", "Alice"));
        when(types.getPunishmentTypeName(server, 18)).thenReturn("Cheating (deleted)");
        when(roles.panelPerformer(server, OWNER_EMAIL)).thenReturn(new PerformerAuthority(OWNER_EMAIL, null, true, true));

        List<RecentPunishmentResponse> recent = service.getRecentPunishments(server, OWNER_EMAIL, 10);
        assertThat(recent).first().satisfies(started -> {
            assertThat(started.type()).isEqualTo("Cheating (deleted)");
            assertThat(started.issuerName()).isEqualTo("Alice");
            assertThat(started.playerUuid()).isEqualTo("uuid");
            assertThat(started.active()).isTrue();
        });
        assertThat(recent).extracting(RecentPunishmentResponse::active).containsExactly(true, false);
    }

    @Test
    void theTicketFeedIsRefusedWithoutTicketViewAllBeforeAnyTicketIsRead() {
        staffHolding(PermissionService.ADMIN_AUDIT_VIEW_DASHBOARD, PermissionService.PUNISHMENT_VIEW);

        assertThatThrownBy(() -> service.getRecentTickets(server, STAFF_EMAIL, 10)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(dashboard);
    }

    @Test
    void theTicketFeedIsShownToHoldersOfTicketViewAll() {
        staffHolding(PermissionService.ADMIN_AUDIT_VIEW_DASHBOARD, PermissionService.TICKET_VIEW_ALL);
        when(dashboard.findRecentTickets(anyInt())).thenReturn(List.of());

        assertThat(service.getRecentTickets(server, STAFF_EMAIL, 10)).isEmpty();
    }

    @Test
    void recentTicketsShowTheFirstReplyAndFallBackWithoutSubjectAndCreator() {
        staffHolding(PermissionService.TICKET_VIEW_ALL);
        TicketSummary complete = TicketSummary.builder()
            .id("BUG-2").type(TicketCategory.BUG).subject("Broken door").status(TicketStatus.OPEN)
            .priority(TicketPriority.HIGH).creatorName("Alice").createdAt(NOW).build();
        TicketSummary bare = TicketSummary.builder()
            .id("SUPPORT-1").type(TicketCategory.SUPPORT).status(TicketStatus.CLOSED)
            .priority(TicketPriority.NORMAL).createdAt(WEEK_AGO).build();
        when(dashboard.findRecentTickets(10)).thenReturn(List.of(complete, bare));
        when(tickets.firstReplies(List.of("BUG-2", "SUPPORT-1")))
            .thenReturn(Map.of("BUG-2", TicketReply.builder().content("It does not open").build()));

        assertThat(service.getRecentTickets(server, STAFF_EMAIL, 10)).containsExactly(
            new RecentTicketResponse("BUG-2", "Broken door", "It does not open", "open", "high", NOW, "Alice", "bug"),
            new RecentTicketResponse("SUPPORT-1", "No Subject", null, "closed", "normal", WEEK_AGO, "Unknown", "support"));
    }

    @Test
    void recentTicketsAreCappedAtTwenty() {
        staffHolding(PermissionService.TICKET_VIEW_ALL);

        service.getRecentTickets(server, STAFF_EMAIL, 50);

        verify(dashboard).findRecentTickets(20);
    }

    @Test
    void thePunishmentFeedIsRefusedWithoutThePlayerViewRuleBeforeAnyPunishmentIsRead() {
        staffHolding(PermissionService.ADMIN_AUDIT_VIEW_DASHBOARD, PermissionService.TICKET_VIEW_ALL);

        assertThatThrownBy(() -> service.getRecentPunishments(server, STAFF_EMAIL, 10)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(punishments, issuers);
    }

    @Test
    void thePunishmentFeedIsShownToStaffWhoMayApplyAPunishment() {
        staffHolding(PermissionService.ADMIN_AUDIT_VIEW_DASHBOARD);
        when(permissions.hasAnyPermissionWithPrefix(server, STAFF_ROLE, PermissionService.PUNISHMENT_APPLY_PREFIX))
            .thenReturn(true);
        when(punishments.findRecent(WEEK_AGO, 10)).thenReturn(List.of());

        assertThat(service.getRecentPunishments(server, STAFF_EMAIL, 10)).isEmpty();
    }

    @Test
    void anUnidentifiedCallerGetsNeitherFeed() {
        when(roles.panelPerformer(server, null)).thenReturn(PerformerAuthority.unidentified());

        assertThatThrownBy(() -> service.getRecentTickets(server, null, 10)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.getRecentPunishments(server, null, 10)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(dashboard, punishments);
    }

    private void staffHolding(String... held) {
        List<String> granted = List.of(held);
        when(roles.panelPerformer(server, STAFF_EMAIL)).thenReturn(new PerformerAuthority(STAFF_EMAIL, STAFF_ROLE, false, true));
        when(permissions.hasPermission(eq(server), eq(STAFF_ROLE), anyString()))
            .thenAnswer(call -> granted.contains(call.getArgument(2, String.class)));
    }
}
