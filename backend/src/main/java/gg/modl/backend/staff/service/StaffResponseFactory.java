package gg.modl.backend.staff.service;

import gg.modl.backend.staff.data.Invitation;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.dto.response.StaffResponse;
import java.util.List;

final class StaffResponseFactory {
    private StaffResponseFactory() {
    }

    static StaffResponse active(Staff staff, String roleName) {
        return active(staff, roleName, List.of());
    }

    static StaffResponse active(Staff staff, String roleName, List<StaffResponse.Action> allowedActions) {
        return new StaffResponse(
            staff.getId(),
            staff.getEmail(),
            staff.getUsername(),
            roleName,
            StaffResponse.Kind.ACTIVE,
            staff.getAssignedMinecraftUuid(),
            staff.getAssignedMinecraftUsername(),
            staff.getCreatedAt(),
            allowedActions
        );
    }

    static StaffResponse invited(Invitation invitation, String roleName, List<StaffResponse.Action> allowedActions) {
        return new StaffResponse(
            invitation.getId(),
            invitation.getEmail(),
            null,
            roleName,
            StaffResponse.Kind.INVITATION,
            null,
            null,
            invitation.getCreatedAt(),
            allowedActions
        );
    }
}
