package gg.modl.backend.staff.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.InvitationRepository;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class StaffServiceOffboardingTest {
    private static final RoleAuthorization.PerformerAuthority OWNER =
        new RoleAuthorization.PerformerAuthority("new-owner@example.com", null, true, true);

    private final Server server = TestServers.server("Server", "new-owner@example.com");
    private StaffRepository staffRepository;
    private InvitationRepository invitationRepository;
    private AccountOffboarding accountOffboarding;
    private PermissionService permissionService;
    private PanelActionAuditor auditor;
    private TicketRepository tickets;
    private StaffChanges staffChanges;
    private RankLocks rankLocks;
    private StaffService service;

    @BeforeEach
    void setUp() {
        staffRepository = mock(StaffRepository.class);
        invitationRepository = mock(InvitationRepository.class);
        accountOffboarding = mock(AccountOffboarding.class);
        permissionService = mock(PermissionService.class);
        auditor = mock(PanelActionAuditor.class);
        tickets = mock(TicketRepository.class);
        staffChanges = mock(StaffChanges.class);
        rankLocks = mock(RankLocks.class);
        service = new StaffService(invitationRepository, staffRepository, permissionService, mock(RoleAuthorization.class),
            mock(EffectiveStaffRoles.class), rankLocks, accountOffboarding, mock(GeneralSettingsService.class),
            new AssignedTickets(tickets, mock(TicketPanelInvalidation.class)), staffChanges, auditor,
            new ImmediateUnitOfWork(), Clock.systemUTC());
    }

    @Test
    void removingAStaffMemberIsAuditedByUsernameWithoutAnyEmail() {
        Staff moderator = staff("staff-1", "mod@example.com", "moderator");
        moderator.setUsername("mod");
        when(invitationRepository.findById("staff-1")).thenReturn(Optional.empty());
        stored(moderator);
        when(staffRepository.deleteById("staff-1")).thenReturn(true);

        service.deleteStaff(server, "staff-1", OWNER);

        verify(auditor).recordStaffAction(server, OWNER.email(), "Removed staff member mod");
        verify(auditor, never()).recordStaffAction(any(), any(), contains("@"));
    }

    @Test
    void revokingAnInvitationIsAuditedByRoleWithoutTheInvitedEmail() {
        Invitation invitation = Invitation.builder().id("invite-1").email("invitee@example.com").roleId("moderator").build();
        when(invitationRepository.findById("invite-1")).thenReturn(Optional.of(invitation));
        when(invitationRepository.deleteById("invite-1")).thenReturn(true);
        when(permissionService.resolveRoleName(server, "moderator")).thenReturn("Moderator");

        assertThat(service.deleteStaff(server, "invite-1", OWNER)).isTrue();

        verify(auditor).recordStaffAction(server, OWNER.email(), "Revoked a staff invitation for the Moderator role");
        verify(auditor, never()).recordStaffAction(any(), any(), contains("@"));
    }

    @Test
    void aFailedRemovalRecordsNothing() {
        when(invitationRepository.findById("staff-1")).thenReturn(Optional.empty());
        stored(staff("staff-1", "mod@example.com", "moderator"));
        when(staffRepository.deleteById("staff-1")).thenReturn(false);

        assertThat(service.deleteStaff(server, "staff-1", OWNER)).isFalse();

        verify(auditor, never()).recordStaffAction(any(), any(), any());
    }

    @Test
    void removingAStaffMemberRevokesEveryWayTheyCouldStillGetIn() {
        Staff moderator = staff("staff-1", "mod@example.com", "moderator");
        when(invitationRepository.findById("staff-1")).thenReturn(Optional.empty());
        stored(moderator);
        when(staffRepository.deleteById("staff-1")).thenReturn(true);

        assertThat(service.deleteStaff(server, "staff-1", RoleAuthorization.PerformerAuthority.unidentified())).isTrue();

        verify(staffRepository).deleteById("staff-1");
        verify(tickets).releaseAssignee("staff-1");
        verify(accountOffboarding).revokeAllAccess(server, "mod@example.com");
    }

    @Test
    void aRemovalWritesTheTicketsBeforeItLocksTheStaffRow() {
        stored(staff("staff-1", "mod@example.com", "moderator"));
        when(staffRepository.deleteById("staff-1")).thenReturn(true);

        assertThat(service.deleteStaff(server, "staff-1", OWNER)).isTrue();

        InOrder order = inOrder(tickets, rankLocks, staffRepository);
        order.verify(tickets).releaseAssignee("staff-1");
        order.verify(rankLocks).lockStaff(server, OWNER, "staff-1");
        order.verify(staffRepository).deleteById("staff-1");
    }

    @Test
    void aRenameDuringTheRemovalStartsItAgainWithTheNewName() {
        Staff renamed = staff("staff-1", "mod@example.com", "moderator");
        renamed.setUsername("Renamed");
        when(staffRepository.findById("staff-1"))
            .thenReturn(Optional.of(staff("staff-1", "mod@example.com", "moderator")))
            .thenReturn(Optional.of(renamed));
        when(staffRepository.findByIdForUpdate("staff-1")).thenReturn(Optional.of(renamed));
        when(staffRepository.deleteById("staff-1")).thenReturn(true);

        assertThat(service.deleteStaff(server, "staff-1", OWNER)).isTrue();

        verify(tickets).releaseAssignee("renamed");
        verify(staffRepository, times(1)).deleteById("staff-1");
        verify(accountOffboarding, times(1)).revokeAllAccess(server, "mod@example.com");
    }

    @Test
    void anAssignmentDuringTheRemovalStartsItAgain() {
        stored(staff("staff-1", "mod@example.com", "moderator"));
        when(tickets.isAssignee("staff-1")).thenReturn(true).thenReturn(false);
        when(staffRepository.deleteById("staff-1")).thenReturn(true);

        assertThat(service.deleteStaff(server, "staff-1", OWNER)).isTrue();

        verify(tickets, times(2)).releaseAssignee("staff-1");
        verify(staffRepository, times(1)).deleteById("staff-1");
    }

    @Test
    void aFormerOwnerWithoutAStaffRoleLosesEveryAccessAndTheirOwnerRecord() {
        Staff ownerRecord = staff("owner-record", "old-owner@example.com", RoleAuthorization.SUPER_ADMIN_ROLE_ID);
        when(staffRepository.findByEmail("old-owner@example.com")).thenReturn(Optional.of(ownerRecord));
        when(staffRepository.findByIdForUpdate("owner-record")).thenReturn(Optional.of(ownerRecord));

        service.offboardPreviousAdminEmail(server, "old-owner@example.com");

        verify(staffRepository).deleteById("owner-record");
        verify(tickets).releaseAssignee("owner-record");
        verify(accountOffboarding).revokeAllAccess(server, "old-owner@example.com");
    }

    @Test
    void aFormerOwnerWithoutAnyRecordIsStillSignedOutEverywhere() {
        when(staffRepository.findByEmail("old-owner@example.com")).thenReturn(Optional.empty());

        service.offboardPreviousAdminEmail(server, "old-owner@example.com");

        verify(staffRepository, never()).deleteById(anyString());
        verify(accountOffboarding).revokeAllAccess(server, "old-owner@example.com");
    }

    @Test
    void aFormerOwnerWhoIsAlsoStaffKeepsTheirStaffAccessButLosesTheirOwnerSessions() {
        when(staffRepository.findByEmail("old-owner@example.com"))
            .thenReturn(Optional.of(staff("staff-2", "old-owner@example.com", "admin")));

        service.offboardPreviousAdminEmail(server, "old-owner@example.com");

        verify(staffRepository, never()).deleteById(anyString());
        verify(accountOffboarding).endSessions(server, "old-owner@example.com");
        verify(tickets, never()).releaseAssignee(anyString());
        verify(staffChanges).accessChanged(server, "old-owner@example.com");
        verify(accountOffboarding, never()).revokeAllAccess(any(), anyString());
    }

    @Test
    void thereIsNothingToOffboardWhenTheInstanceHadNoOwner() {
        service.offboardPreviousAdminEmail(server, null);

        verify(accountOffboarding, never()).revokeAllAccess(any(), any());
        verify(accountOffboarding, never()).endSessions(any(), any());
    }

    private void stored(Staff staff) {
        when(staffRepository.findById(staff.requireId())).thenReturn(Optional.of(staff));
        when(staffRepository.findByIdForUpdate(staff.requireId())).thenReturn(Optional.of(staff));
    }

    private static Staff staff(String id, String email, String roleId) {
        return Staff.builder().id(id).email(email).username(id).roleId(roleId).build();
    }
}
