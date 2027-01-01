package gg.modl.backend.staff.service;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.RoleAuthorization;
import gg.modl.backend.role.service.StaffRights;
import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.response.StaffResponse.Action;
import java.util.ArrayList;
import java.util.List;

final class StaffMemberActions {
    private final StaffRights rights;
    private final RoleAuthorization.PerformerAuthority performer;
    private final List<StaffRole> grantableRoles;

    StaffMemberActions(StaffRights rights, RoleAuthorization.PerformerAuthority performer) {
        this.rights = rights;
        this.performer = performer;
        this.grantableRoles = rights.grantableRoles();
    }

    List<StaffRole> grantableRoles() {
        return grantableRoles;
    }

    List<Action> on(Staff staff) {
        List<Action> allowed = new ArrayList<>();
        if (rights.mayActOn(staff)) {
            if (!grantableRoles.isEmpty()) {
                allowed.add(Action.CHANGE_ROLE);
            }
            allowed.add(Action.REMOVE);
        }
        if (rights.mayActOn(staff) || isOwnAccount(performer, staff)) {
            allowed.add(Action.RENAME);
        }
        if (rights.mayAssignMinecraftPlayer(staff)) {
            allowed.add(Action.ASSIGN_MINECRAFT_PLAYER);
        }
        return allowed;
    }

    static boolean isOwnAccount(RoleAuthorization.PerformerAuthority performer, Staff staff) {
        String performerEmail = EmailAddressUtil.normalize(performer.email());
        return performer.identified() && performerEmail != null
            && performerEmail.equals(EmailAddressUtil.normalize(staff.getEmail()));
    }

    List<Action> on(Invitation invitation) {
        List<Action> allowed = new ArrayList<>();
        if (rights.mayGrant(invitation.getRoleId())) {
            allowed.add(Action.RESEND_INVITATION);
        }
        if (rights.mayRevokeInvitation(invitation.getRoleId())) {
            allowed.add(Action.CANCEL_INVITATION);
        }
        return allowed;
    }
}
