package gg.modl.backend.staff.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.log.service.AuditActor;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.role.service.RankLocks;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StaffRenameService {
    private final StaffRepository staffRepository;
    private final OwnerStaffRecords ownerStaffRecords;
    private final AssignedTickets assignedTickets;
    private final PermissionService permissionService;
    private final RoleAuthorization roleAuthorization;
    private final RankLocks rankLocks;
    private final StaffChanges staffChanges;
    private final PanelActionAuditor panelActionAuditor;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public Optional<StaffResponse> rename(Server server, String email, String requestedName,
                                          RoleAuthorization.PerformerAuthority performer) {
        roleAuthorization.requireStaffManage(server, performer, PermissionService.ADMIN_STAFF_MANAGE_MEMBERS);
        String newName = StaffUsernames.chosen(requestedName);
        return unitOfWork.write(() -> ownerStaffRecords.findOrCreate(server, email)
                .flatMap(found -> renameFound(server, found, newName, performer)))
            .map(staff -> StaffResponseFactory.active(staff, permissionService.effectiveRoleName(server, staff)));
    }

    private Optional<Staff> renameFound(Server server, Staff found, String newName, RoleAuthorization.PerformerAuthority performer) {
        String staffId = found.requireId();
        assignedTickets.rename(server, found, newName);
        rankLocks.lockStaff(server, performer, staffId);
        Optional<Staff> locked = staffRepository.findByIdForUpdate(staffId);
        if (locked.isEmpty()) {
            return locked;
        }
        Staff staff = locked.get();
        assignedTickets.requireRenamed(found, staff, newName);
        rankLocks.lockRoles(performer, staff.getRoleId());
        if (!StaffMemberActions.isOwnAccount(performer, staff)) {
            roleAuthorization.assertCanActOnStaff(server, performer, staff);
        }
        if (newName.equals(staff.getUsername())) {
            return locked;
        }
        StaffUsernames.requireAvailable(newName, UsernameHolder.of(server, staff.getEmail()), permissionService.getRolesByRank(server),
            staffRepository.findAll().stream().filter(other -> !staffId.equals(other.getId())));
        if (!staffRepository.rename(staffId, newName, clock.instant())) {
            return Optional.empty();
        }
        staffChanges.accessChanged(server, staff.getEmail());
        panelActionAuditor.recordStaffAction(server, performer.email(), "Renamed staff member " + nameOf(staff.getUsername())
            + " to " + nameOf(newName));
        return staffRepository.findById(staffId);
    }

    private static String nameOf(String username) {
        return AuditActor.named(username).displayName();
    }
}
