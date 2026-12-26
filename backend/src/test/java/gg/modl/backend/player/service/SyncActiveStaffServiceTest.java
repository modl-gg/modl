package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.dto.response.ActiveStaffMemberView;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.AssignedMinecraftStaff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.SyncActiveStaffMember;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SyncActiveStaffServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String STAFF_UUID = "11111111-2222-3333-4444-555555555555";

    private final Server server = TestServers.server("server", "admin@example.com");
    private final StaffRepository staffRepository = mock(StaffRepository.class);
    private final PermissionService permissionService = mock(PermissionService.class);
    private final SyncActiveStaffService service = new SyncActiveStaffService(staffRepository,
        new EffectiveStaffRoles(permissionService,
            new RoleAuthorization(permissionService, staffRepository, mock(StaffLookupCache.class))),
        Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aZonedIpv6AddressKeepsItsTwoFactorSession() {
        givenSession("fe80::1");

        assertThat(sessionValidFrom("fe80::1%eth0")).isTrue();
    }

    @Test
    void anotherAddressHasNoTwoFactorSession() {
        givenSession("fe80::1");

        assertThat(sessionValidFrom("fe80::2%eth0")).isFalse();
        assertThat(sessionValidFrom(null)).isFalse();
    }

    @Test
    void thePluginReceivesTheEffectivePermissionsOfTheRoleSoItNeverExpandsParentsItself() {
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(List.of(PermissionService.TICKET_VIEW_ALL,
            PermissionService.TICKET_VIEW_ALL_NOTES, PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_PARDON,
            PermissionService.PLAYER_NOTE));
        when(permissionService.getRolesByIds(server, List.of("helper"))).thenReturn(Map.of("helper",
            role("helper", "Helper", PermissionService.TICKET_VIEW_ALL, PermissionService.PUNISHMENT_MODIFY, "admin.audit.rollback")));
        givenSession("fe80::1");

        assertThat(service.getActiveStaffMembers(server, Map.of()).getFirst().permissions()).isEqualTo(List.of(
            PermissionService.TICKET_VIEW_ALL, PermissionService.PUNISHMENT_MODIFY, PermissionService.PUNISHMENT_MODIFY_PARDON));
    }

    @Test
    void theOwnerIsSentAsSuperAdminWhateverRoleTheirRowHolds() {
        List<String> everyPermission = givenRolesAndPermissions();

        for (String storedRole : List.of(RoleAuthorization.SUPER_ADMIN_ROLE_ID, "helper")) {
            givenStaff("admin@example.com", storedRole);

            ActiveStaffMemberView owner = service.getActiveStaffMembers(server, Map.of()).getFirst();

            assertThat(owner.superAdmin()).isTrue();
            assertThat(owner.staffRole()).isEqualTo("Super Admin");
            assertThat(owner.permissions()).isEqualTo(everyPermission);
        }
    }

    @Test
    void aSuperAdminRoleLeftOnAnotherAccountGrantsNothing() {
        givenRolesAndPermissions();
        givenStaff("mod@example.com", RoleAuthorization.SUPER_ADMIN_ROLE_ID);

        ActiveStaffMemberView former = service.getActiveStaffMembers(server, Map.of()).getFirst();

        assertThat(former.superAdmin()).isFalse();
        assertThat(former.staffRole()).isEmpty();
        assertThat(former.permissions()).isEmpty();
    }

    @Test
    void theStaffEmailNeverLeavesForAMinecraftServer() {
        givenSession("fe80::1");

        ActiveStaffMemberView entry = service.getActiveStaffMembers(server, Map.of()).getFirst();

        assertThat(ActiveStaffMemberView.class.getRecordComponents()).extracting(RecordComponent::getName)
            .doesNotContain("email");
        assertThat(entry.toString()).doesNotContain("mod@example.com");
        assertThat(new SyncProtoFactory().toActiveStaffMember(entry).toString()).doesNotContain("mod@example.com");
        assertThat(SyncActiveStaffMember.getDescriptor().findFieldByName("email")).isNull();
    }

    private List<String> givenRolesAndPermissions() {
        List<String> everyPermission = List.of(PermissionService.TICKET_VIEW_ALL, PermissionService.PUNISHMENT_MODIFY);
        when(permissionService.getGrantablePermissionIds(server)).thenReturn(everyPermission);
        when(permissionService.getRolesByIds(server, List.of("helper")))
            .thenReturn(Map.of("helper", role("helper", "Helper", PermissionService.TICKET_VIEW_ALL)));
        when(permissionService.getRolesByIds(server, List.of(RoleAuthorization.SUPER_ADMIN_ROLE_ID)))
            .thenReturn(Map.of(RoleAuthorization.SUPER_ADMIN_ROLE_ID,
                role(RoleAuthorization.SUPER_ADMIN_ROLE_ID, "Super Admin", PermissionService.TICKET_VIEW_ALL)));
        return everyPermission;
    }

    private static StaffRole role(String id, String name, String... permissions) {
        return StaffRole.builder().id(id).name(name).permissions(List.of(permissions)).build();
    }

    private void givenSession(String ip) {
        when(staffRepository.findAssignedMinecraftStaff()).thenReturn(List.of(new AssignedMinecraftStaff("staff-1",
            STAFF_UUID, Staff.builder()
                .id("staff-1")
                .email("mod@example.com")
                .username("Mod")
                .roleId("helper")
                .assignedMinecraftUuid(STAFF_UUID)
                .twoFactorSessionIp(ip)
                .twoFactorSessionExpiresAt(NOW.toEpochMilli() + 60_000)
                .build())));
    }

    private void givenStaff(String email, String roleId) {
        when(staffRepository.findAssignedMinecraftStaff()).thenReturn(List.of(new AssignedMinecraftStaff("staff-1",
            STAFF_UUID, Staff.builder().id("staff-1").email(email).username("Mod").roleId(roleId)
                .assignedMinecraftUuid(STAFF_UUID).build())));
    }

    private boolean sessionValidFrom(String ip) {
        Map<String, String> ips = ip == null ? Map.of() : Map.of(STAFF_UUID, ip);
        return service.getActiveStaffMembers(server, ips).getFirst().twoFactorSessionValid();
    }
}
