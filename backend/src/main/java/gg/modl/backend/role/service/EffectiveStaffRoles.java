package gg.modl.backend.role.service;

import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EffectiveStaffRoles {
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;

    public ResolvedRoles forStaff(Server server, Collection<Staff> staff) {
        List<String> roleIds = staff.stream()
            .map(member -> RoleAuthorization.effectiveRoleId(server, member))
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        return new ResolvedRoles(server, permissionService.getRolesByIds(server, roleIds),
            roleAuthorization.effectivePermissionsOf(server));
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class ResolvedRoles {
        private final Server server;
        private final Map<String, StaffRole> rolesById;
        private final Function<StaffRole, List<String>> permissionsOfRole;

        public String roleName(Staff staff) {
            String roleId = effectiveRoleId(staff);
            if (roleId == null) {
                return "";
            }
            StaffRole role = rolesById.get(roleId);
            return role != null ? role.getName() : roleId;
        }

        public boolean isSuperAdmin(Staff staff) {
            return RoleAuthorization.isSuperAdminRoleId(effectiveRoleId(staff));
        }

        public List<String> permissions(Staff staff) {
            String roleId = effectiveRoleId(staff);
            StaffRole role = roleId != null ? rolesById.get(roleId) : null;
            return role != null ? permissionsOfRole.apply(role) : List.of();
        }

        private @Nullable String effectiveRoleId(Staff staff) {
            return RoleAuthorization.effectiveRoleId(server, staff);
        }
    }
}
