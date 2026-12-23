package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.util.IpAddresses;
import gg.modl.backend.player.dto.response.ActiveStaffMemberView;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.repository.StaffRoleRepository;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.AssignedMinecraftStaff;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SyncActiveStaffService {
    private final StaffRepository staffRepository;
    private final StaffRoleRepository staffRoleRepository;
    private final RoleAuthorization roleAuthorization;
    private final Clock clock;

    public List<ActiveStaffMemberView> getActiveStaffMembers(Server server, Map<String, String> onlinePlayerIps) {
        List<AssignedMinecraftStaff> staffWithMinecraft = staffRepository.findAssignedMinecraftStaff();
        Map<String, StaffRole> rolesById = loadRolesById(staffWithMinecraft);
        Function<StaffRole, List<String>> effectivePermissions = roleAuthorization.effectivePermissionsOf(server);
        long now = clock.millis();

        List<ActiveStaffMemberView> result = new ArrayList<>();
        for (AssignedMinecraftStaff assigned : staffWithMinecraft) {
            Staff staff = assigned.staff();
            String roleId = RoleAuthorization.effectiveRoleId(server, staff);
            StaffRole role = roleId != null ? rolesById.get(roleId) : null;
            List<String> permissions = role != null ? effectivePermissions.apply(role) : List.of();
            String roleName = role != null ? role.getName() : (roleId != null ? roleId : "");

            String currentIp = onlinePlayerIps.get(assigned.minecraftUuid());
            boolean sessionValid = staff.getTwoFactorSessionExpiresAt() != null
                                   && staff.getTwoFactorSessionExpiresAt() > now
                                   && staff.getTwoFactorSessionIp() != null
                                   && staff.getTwoFactorSessionIp().equals(IpAddresses.withoutZoneIfStorable(currentIp));

            result.add(new ActiveStaffMemberView(
                assigned.minecraftUuid(),
                Objects.requireNonNullElse(staff.getAssignedMinecraftUsername(), ""),
                Objects.requireNonNullElse(staff.getUsername(), ""),
                assigned.id(),
                roleName,
                RoleAuthorization.isSuperAdminRoleId(roleId),
                permissions,
                sessionValid));
        }

        return result;
    }

    private Map<String, StaffRole> loadRolesById(List<AssignedMinecraftStaff> staffMembers) {
        Set<String> roleIds = new HashSet<>();
        for (AssignedMinecraftStaff assigned : staffMembers) {
            Staff staff = assigned.staff();
            if (staff.getRoleId() != null && !staff.getRoleId().isBlank()) {
                roleIds.add(staff.getRoleId());
            }
        }
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        Map<String, StaffRole> result = new HashMap<>();
        for (StaffRole role : staffRoleRepository.findByIds(roleIds)) {
            result.put(role.getId(), role);
        }
        return result;
    }
}
