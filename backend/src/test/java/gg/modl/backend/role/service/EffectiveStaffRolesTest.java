package gg.modl.backend.role.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.role.service.EffectiveStaffRoles.ResolvedRoles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.staff.service.StaffLookupCache;
import gg.modl.backend.support.TestServers;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class EffectiveStaffRolesTest {
    private static final StaffRole SUPER_ADMIN = StaffRole.builder()
        .id(RoleAuthorization.SUPER_ADMIN_ROLE_ID).name("Super Admin").order(0).permissions(List.of()).build();
    private static final StaffRole HELPER = StaffRole.builder()
        .id("helper").name("Helper").order(3).permissions(List.of(PermissionService.TICKET_MANAGE)).build();

    private final Server server = TestServers.server("server", "owner@example.com");
    private final StaffRoleRepository roles = mock(StaffRoleRepository.class);
    private final PermissionService permissions =
        new PermissionService(roles, mock(PunishmentTypeService.class), mock(StaffRepository.class));
    private final EffectiveStaffRoles effectiveRoles = new EffectiveStaffRoles(permissions,
        new RoleAuthorization(permissions, mock(StaffRepository.class), mock(StaffLookupCache.class)));

    @Test
    void theOwnerIsSuperAdminWithEveryPermissionWhateverRoleIsStored() {
        when(roles.findByIds(Set.of(RoleAuthorization.SUPER_ADMIN_ROLE_ID))).thenReturn(List.of(SUPER_ADMIN));
        Staff owner = staff("owner@example.com", "helper");

        ResolvedRoles resolved = effectiveRoles.forStaff(server, List.of(owner));

        assertThat(resolved.roleName(owner)).isEqualTo("Super Admin");
        assertThat(resolved.isSuperAdmin(owner)).isTrue();
        assertThat(resolved.permissions(owner)).isEqualTo(permissions.getGrantablePermissionIds(server));
    }

    @Test
    void aStoredSuperAdminRoleGivesAnyoneElseNothing() {
        Staff stale = staff("former-owner@example.com", RoleAuthorization.SUPER_ADMIN_ROLE_ID);

        ResolvedRoles resolved = effectiveRoles.forStaff(server, List.of(stale));

        assertThat(resolved.roleName(stale)).isEmpty();
        assertThat(resolved.isSuperAdmin(stale)).isFalse();
        assertThat(resolved.permissions(stale)).isEmpty();
    }

    @Test
    void aDeletedRoleShowsItsIdAndNoRoleShowsNothing() {
        Staff ofDeletedRole = staff("one@example.com", "custom-gone");
        Staff withoutRole = staff("two@example.com", null);

        ResolvedRoles resolved = effectiveRoles.forStaff(server, List.of(ofDeletedRole, withoutRole));

        assertThat(resolved.roleName(ofDeletedRole)).isEqualTo("custom-gone");
        assertThat(resolved.permissions(ofDeletedRole)).isEmpty();
        assertThat(resolved.roleName(withoutRole)).isEmpty();
        assertThat(resolved.permissions(withoutRole)).isEmpty();
    }

    @Test
    void theRolesOfManyStaffAreLoadedOnceAndGrantTheirSubPermissions() {
        when(roles.findByIds(Set.of("helper", RoleAuthorization.SUPER_ADMIN_ROLE_ID))).thenReturn(List.of(SUPER_ADMIN, HELPER));
        List<Staff> staff = List.of(staff("owner@example.com", null), staff("one@example.com", "helper"), staff("two@example.com", "helper"));

        ResolvedRoles resolved = effectiveRoles.forStaff(server, staff);

        assertThat(staff).extracting(resolved::roleName).containsExactly("Super Admin", "Helper", "Helper");
        assertThat(resolved.permissions(staff.getLast())).containsExactly(
            PermissionService.TICKET_MANAGE, PermissionService.TICKET_MANAGE_TAGS, PermissionService.TICKET_MANAGE_HIDE);
        verify(roles, times(1)).findByIds(Set.of("helper", RoleAuthorization.SUPER_ADMIN_ROLE_ID));
        verifyNoMoreInteractions(roles);
    }

    private static Staff staff(String email, @Nullable String roleId) {
        return Staff.builder().email(email).roleId(roleId).build();
    }
}
