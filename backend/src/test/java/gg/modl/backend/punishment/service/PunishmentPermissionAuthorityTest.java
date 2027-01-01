package gg.modl.backend.punishment.service;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.service.LifecycleHarness.PLAYER_UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.dto.request.CreatePunishmentRequest;
import gg.modl.backend.punishment.dto.request.ReportReplyRequest;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.service.TicketChange;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class PunishmentPermissionAuthorityTest {
    private static final PunishmentIssuer MOD = PunishmentIssuer.staff("Mod", "staff-1");
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String STALE_SUPER_ADMIN_EMAIL = "old-owner@example.com";
    private static final String MODERATOR_EMAIL = "mod@example.com";
    private static final String MODERATOR_ROLE_ID = "moderator";
    private static final String BAN_APPLY_PERMISSION = "punishment.apply.2";
    private static final List<String> REPORT = List.of("PLAYER-123456");
    private static final List<String> NO_TICKETS = List.of();

    private final Server server = TestServers.server("server", ADMIN_EMAIL);
    private final StaffLookupCache staffLookupCache = mock(StaffLookupCache.class);
    private final LifecycleHarness harness = new LifecycleHarness(
        permissions -> new RoleAuthorization(permissions, mock(StaffRepository.class), staffLookupCache));

    @Test
    void staleSuperAdminRoleOnANonAdminEmailGrantsNothing() {
        givenStaff(STALE_SUPER_ADMIN_EMAIL, RoleAuthorization.SUPER_ADMIN_ROLE_ID, BAN_APPLY_PERMISSION);

        assertRefused(STALE_SUPER_ADMIN_EMAIL, NO_TICKETS, null);
    }

    @Test
    void serverAdministratorBypassesTypePermissions() {
        assertIssued(ADMIN_EMAIL, NO_TICKETS, null);
    }

    @Test
    void staffWithTheApplyPermissionIsAllowed() {
        givenModerator(BAN_APPLY_PERMISSION);

        assertIssued(MODERATOR_EMAIL, NO_TICKETS, null);
    }

    @Test
    void linkingTicketsWhenIssuingNeedsTheTicketLinkPermission() {
        givenModerator(BAN_APPLY_PERMISSION, PermissionService.TICKET_CLOSE_ALL);
        assertRefused(MODERATOR_EMAIL, REPORT, null);

        givenModerator(BAN_APPLY_PERMISSION, PermissionService.TICKET_CLOSE_ALL, PermissionService.PUNISHMENT_MODIFY_TICKETS);
        assertIssued(MODERATOR_EMAIL, REPORT, null);
    }

    @Test
    void attachingAReportWhenIssuingNeedsThePermissionToCloseTickets() {
        givenModerator(BAN_APPLY_PERMISSION, PermissionService.PUNISHMENT_MODIFY_TICKETS);

        assertRefused(MODERATOR_EMAIL, REPORT, null);
    }

    @Test
    void replyingToTheReportWhenIssuingNeedsThePermissionToReply() {
        ReportReplyRequest reply = new ReportReplyRequest(REPORT.getFirst(),
            new AddReplyRequest(new TicketAuthor("Mod", null), "We accepted your report.", null, "Accept", null));
        givenModerator(BAN_APPLY_PERMISSION, PermissionService.PUNISHMENT_MODIFY_TICKETS, PermissionService.TICKET_CLOSE_ALL);
        assertRefused(MODERATOR_EMAIL, REPORT, reply);

        givenModerator(BAN_APPLY_PERMISSION, PermissionService.PUNISHMENT_MODIFY_TICKETS, PermissionService.TICKET_CLOSE_ALL,
            TicketChange.REPLY.permission());
        assertIssued(MODERATOR_EMAIL, REPORT, reply);
    }

    @Test
    void theServerAdministratorLinksTicketsWithoutTheTicketLinkPermission() {
        assertIssued(ADMIN_EMAIL, REPORT, null);
    }

    @Test
    void staffWithoutTheApplyPermissionIsRejected() {
        givenModerator();

        assertRefused(MODERATOR_EMAIL, NO_TICKETS, null);
    }

    @Test
    void anEmailWithNoStaffRecordIsRejected() {
        when(staffLookupCache.findByEmail(server, "ghost@example.com")).thenReturn(Optional.empty());

        assertRefused("ghost@example.com", NO_TICKETS, null);
    }

    @Test
    void anUnauthenticatedCallerIsRejected() {
        assertRefused(null, NO_TICKETS, null);
        assertRefused("  ", NO_TICKETS, null);
    }

    @Test
    void theApplyPermissionFollowsTheTypeOrdinalNotItsName() {
        givenModerator("punishment.apply.manual-ban");

        assertRefused(MODERATOR_EMAIL, NO_TICKETS, null);
    }

    @Test
    void anUnknownTypeIsInvalidRatherThanForbidden() {
        givenModerator(BAN_APPLY_PERMISSION);

        assertThatThrownBy(() -> harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, MODERATOR_EMAIL, MOD,
            request(999, NO_TICKETS), null)).isInstanceOf(ValidationException.class);
        verifyNoInteractions(harness.players);
    }

    @Test
    void anAppliedSuggestionNeedsOnlyThePermissionOfItsType() {
        givenModerator();
        assertThatThrownBy(() -> harness.lifecycle.createSuggestedPunishment(server, PLAYER_UUID, MODERATOR_EMAIL,
            request(BAN, REPORT))).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(harness.players, harness.webhooks, harness.logs);

        givenModerator(BAN_APPLY_PERMISSION);
        harness.lifecycle.createSuggestedPunishment(server, PLAYER_UUID, MODERATOR_EMAIL, request(BAN, REPORT));

        assertThat(harness.inserted().getAttachedTicketIds()).isEqualTo(REPORT);
    }

    private void assertRefused(@Nullable String email, List<String> ticketIds, @Nullable ReportReplyRequest reply) {
        assertThatThrownBy(() -> issue(email, ticketIds, reply)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(harness.players, harness.tickets, harness.webhooks, harness.logs);
    }

    private void assertIssued(String email, List<String> ticketIds, @Nullable ReportReplyRequest reply) {
        assertThat(issue(email, ticketIds, reply)).isEqualTo(harness.inserted().getId());
    }

    private String issue(@Nullable String email, List<String> ticketIds, @Nullable ReportReplyRequest reply) {
        return harness.lifecycle.createPanelPunishment(server, PLAYER_UUID, email, MOD, request(BAN, ticketIds), reply);
    }

    private void givenModerator(String... permissions) {
        givenStaff(MODERATOR_EMAIL, MODERATOR_ROLE_ID, permissions);
    }

    private void givenStaff(String email, String roleId, String... permissions) {
        Staff staff = Staff.builder().email(email).roleId(roleId).build();
        when(staffLookupCache.findByEmail(server, email)).thenReturn(Optional.of(staff));
        Set<String> held = Set.of(permissions);
        when(harness.permissions.hasPermission(eq(server), eq(roleId), anyString()))
            .thenAnswer(call -> held.contains(call.<String>getArgument(2)));
    }

    private static CreatePunishmentRequest request(int ordinal, List<String> ticketIds) {
        return new CreatePunishmentRequest(null, null, PunishmentIssuerKind.UNKNOWN, ordinal, null, null, ticketIds, null, null,
            null, "Cheating", null);
    }
}
