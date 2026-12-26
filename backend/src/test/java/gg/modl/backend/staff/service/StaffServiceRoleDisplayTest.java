package gg.modl.backend.staff.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.StoredRoles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.repository.InvitationRepository;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StaffServiceRoleDisplayTest {
    private static final String ADMIN_EMAIL = "owner@example.com";
    private static final String STALE_EMAIL = "stale@example.com";
    private static final String INVITED_EMAIL = "invited@example.com";

    private final StaffRepository staffRepository = mock(StaffRepository.class);
    private final InvitationRepository invitationRepository = mock(InvitationRepository.class);
    private final PermissionService permissionService = StoredRoles.permissionsWith(staffRepository,
        role(RoleAuthorization.SUPER_ADMIN_ROLE_ID, RoleAuthorization.SUPER_ADMIN_ROLE_NAME, 0),
        role("admin", "Admin", 1), role("moderator", "Moderator", 2));
    private final Server server = server();

    @Test
    void theOwnerShowsAsSuperAdminWhateverRoleTheirRecordNames() {
        Staff owner = Staff.builder().id("owner-id").email(ADMIN_EMAIL).username("Owner").roleId("moderator").build();
        when(staffRepository.findAll()).thenReturn(List.of(owner));

        assertEquals(RoleAuthorization.SUPER_ADMIN_ROLE_NAME, roleOf(listed(), ADMIN_EMAIL));
    }

    @Test
    void theOwnerWithoutARecordIsListedAsSuperAdmin() {
        when(staffRepository.findAll()).thenReturn(List.of());

        assertEquals(RoleAuthorization.SUPER_ADMIN_ROLE_NAME, roleOf(listed(), ADMIN_EMAIL));
    }

    @Test
    void aFormerOwnerStillStoredAsSuperAdminShowsNoRole() {
        when(staffRepository.findAll()).thenReturn(List.of(staleSuperAdminStaff()));

        assertEquals("", roleOf(listed(), STALE_EMAIL));
    }

    @Test
    void staffMembersAndPendingInvitationsCarryTheirKind() {
        when(staffRepository.findAll()).thenReturn(List.of(staleSuperAdminStaff()));
        when(invitationRepository.findActive(any(Instant.class))).thenReturn(List.of(invitation("moderator")));

        List<StaffResponse> staff = listed();

        assertEquals(StaffResponse.Kind.ACTIVE, kindOf(staff, STALE_EMAIL));
        assertEquals(StaffResponse.Kind.ACTIVE, kindOf(staff, ADMIN_EMAIL));
        assertEquals(StaffResponse.Kind.INVITATION, kindOf(staff, INVITED_EMAIL));
        assertEquals("Moderator", roleOf(staff, INVITED_EMAIL));
    }

    @Test
    void theOwnerMayDoEverythingExceptChangeTheirOwnAccount() {
        when(staffRepository.findAll()).thenReturn(List.of(member("mod@example.com", "moderator")));
        when(invitationRepository.findActive(any(Instant.class))).thenReturn(List.of(invitation("admin")));

        StaffDirectory directory = directoryFor(RoleAuthorization.PerformerAuthority.owner(ADMIN_EMAIL));

        assertEquals(List.of("Admin", "Moderator"), directory.grantableRoles().stream().map(StaffRole::getName).toList());
        assertEquals(List.of(StaffResponse.Action.ASSIGN_MINECRAFT_PLAYER), actionsOn(directory, ADMIN_EMAIL));
        assertEquals(Set.of(StaffResponse.Action.CHANGE_ROLE, StaffResponse.Action.REMOVE, StaffResponse.Action.ASSIGN_MINECRAFT_PLAYER),
            Set.copyOf(actionsOn(directory, "mod@example.com")));
        assertEquals(Set.of(StaffResponse.Action.RESEND_INVITATION, StaffResponse.Action.CANCEL_INVITATION),
            Set.copyOf(actionsOn(directory, INVITED_EMAIL)));
    }

    @Test
    void aMemberManagerSeesNoActionOnStaffAndInvitationsAtOrAboveTheirRank() {
        when(staffRepository.findAll()).thenReturn(List.of(member("mod@example.com", "moderator"), member("admin@example.com", "admin")));
        when(invitationRepository.findActive(any(Instant.class))).thenReturn(List.of(invitation("moderator")));

        StaffDirectory directory = directoryFor(
            new RoleAuthorization.PerformerAuthority("mod@example.com", "moderator", false, true));

        assertEquals(List.of(), directory.grantableRoles());
        for (String email : List.of(ADMIN_EMAIL, "mod@example.com", "admin@example.com", INVITED_EMAIL)) {
            assertEquals(List.of(), actionsOn(directory, email), email);
        }
    }

    private List<StaffResponse> listed() {
        return directoryFor(RoleAuthorization.PerformerAuthority.owner(ADMIN_EMAIL)).staff();
    }

    private StaffDirectory directoryFor(RoleAuthorization.PerformerAuthority performer) {
        return service().getStaffForPanel(server, performer);
    }

    private static List<StaffResponse.Action> actionsOn(StaffDirectory directory, String email) {
        return entry(directory.staff(), email).allowedActions();
    }

    private static String roleOf(List<StaffResponse> staff, String email) {
        return entry(staff, email).role();
    }

    private static StaffResponse.Kind kindOf(List<StaffResponse> staff, String email) {
        return entry(staff, email).kind();
    }

    private static StaffResponse entry(List<StaffResponse> staff, String email) {
        return staff.stream().filter(entry -> email.equals(entry.email())).findFirst().orElseThrow();
    }

    private StaffService service() {
        RoleAuthorization roleAuthorization = new RoleAuthorization(permissionService, staffRepository, mock(StaffLookupCache.class));
        return new StaffService(
            invitationRepository,
            staffRepository,
            permissionService,
            roleAuthorization,
            new EffectiveStaffRoles(permissionService, roleAuthorization),
            mock(RankLocks.class),
            mock(AccountOffboarding.class),
            mock(GeneralSettingsService.class),
            mock(TicketRepository.class),
            mock(TicketPanelInvalidation.class),
            mock(StaffChanges.class),
            mock(PanelActionAuditor.class),
            new ImmediateUnitOfWork(),
            Clock.systemUTC()
        );
    }

    private static Staff member(String email, String roleId) {
        return Staff.builder().id(email).email(email).username(email).roleId(roleId).build();
    }

    private static Invitation invitation(String roleId) {
        return Invitation.builder()
            .id("invitation-id")
            .email(INVITED_EMAIL)
            .roleId(roleId)
            .createdAt(Instant.EPOCH)
            .build();
    }

    private static StaffRole role(String id, String name, int order) {
        return StaffRole.builder().id(id).name(name).order(order)
            .permissions(List.of(PermissionService.ADMIN_STAFF_MANAGE_MEMBERS)).build();
    }

    private static Staff staleSuperAdminStaff() {
        return Staff.builder()
            .id("stale-staff-id")
            .email(STALE_EMAIL)
            .username("stale")
            .roleId(RoleAuthorization.SUPER_ADMIN_ROLE_ID)
            .build();
    }

    private static Server server() {
        Server server = TestServers.server("Server", ADMIN_EMAIL);
        server.setId("server-id");
        return server;
    }
}
