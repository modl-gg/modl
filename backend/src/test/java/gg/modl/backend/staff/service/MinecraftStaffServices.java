package gg.modl.backend.staff.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.LoginLinkRevocation;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerService;
import gg.modl.backend.punishment.repository.PunishmentRepository;
import gg.modl.backend.role.service.EffectiveStaffRoles;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.support.ImmediateUnitOfWork;
import java.time.Clock;
import java.util.List;

final class MinecraftStaffServices {
    private MinecraftStaffServices() {
    }

    static MinecraftStaffService unlocked(StaffRepository staff, PlayerRepository players, PunishmentRepository punishments,
                                          PermissionService permissions, Clock clock) {
        UnitOfWork unitOfWork = new ImmediateUnitOfWork();
        StaffChanges changes = mock(StaffChanges.class);
        MinecraftAccountAssignments assignments = new MinecraftAccountAssignments(staff, new OwnerStaffRecords(staff, changes, clock),
            mock(LoginLinkRevocation.class), changes, mock(PanelActionAuditor.class), clock);
        RoleAuthorization roleAuthorization = mock(RoleAuthorization.class);
        when(roleAuthorization.effectivePermissionsOf(any())).thenReturn(role -> List.of());
        return new MinecraftStaffService(staff, players, punishments, mock(PlayerService.class), permissions,
            roleAuthorization, new EffectiveStaffRoles(permissions, roleAuthorization), mock(StaffService.class), mock(RankLocks.class),
            assignments, unitOfWork, clock);
    }
}
