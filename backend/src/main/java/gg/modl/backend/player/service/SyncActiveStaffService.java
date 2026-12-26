package gg.modl.backend.player.service;

import gg.modl.backend.infrastructure.util.IpAddresses;
import gg.modl.backend.player.dto.response.ActiveStaffMemberView;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.EffectiveStaffRoles.ResolvedRoles;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.AssignedMinecraftStaff;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SyncActiveStaffService {
    private final StaffRepository staffRepository;
    private final EffectiveStaffRoles effectiveStaffRoles;
    private final Clock clock;

    public List<ActiveStaffMemberView> getActiveStaffMembers(Server server, Map<String, String> onlinePlayerIps) {
        List<AssignedMinecraftStaff> staffWithMinecraft = staffRepository.findAssignedMinecraftStaff();
        ResolvedRoles roles = effectiveStaffRoles.forStaff(server,
            staffWithMinecraft.stream().map(AssignedMinecraftStaff::staff).toList());
        long now = clock.millis();

        List<ActiveStaffMemberView> result = new ArrayList<>();
        for (AssignedMinecraftStaff assigned : staffWithMinecraft) {
            Staff staff = assigned.staff();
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
                roles.roleName(staff),
                roles.isSuperAdmin(staff),
                roles.permissions(staff),
                sessionValid));
        }

        return result;
    }
}
