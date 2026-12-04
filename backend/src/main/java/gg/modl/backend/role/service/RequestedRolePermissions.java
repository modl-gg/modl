package gg.modl.backend.role.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.role.data.StaffRole;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class RequestedRolePermissions {
    private static final String UNKNOWN_PERMISSION_MESSAGE = "Unknown permission";
    private static final String SUPER_ADMIN_ONLY_MESSAGE = "Only the Super Admin can hold this permission: ";
    private static final String NOT_GRANTABLE_MESSAGE = "You do not have authority to grant this permission: ";

    private RequestedRolePermissions() {
    }

    static List<String> resolve(List<String> requested, Collection<String> grantableCatalog,
                                @Nullable StaffRole performerRole, @Nullable StaffRole targetRole) {
        Set<String> catalog = Set.copyOf(grantableCatalog);
        List<String> granted = new ArrayList<>();
        for (String permissionId : new LinkedHashSet<>(requested)) {
            if (permissionId == null) {
                throw new ValidationException(UNKNOWN_PERMISSION_MESSAGE);
            }
            boolean alreadyHeld = targetRole != null && RoleAuthorization.roleGrants(targetRole, permissionId);
            if (!catalog.contains(permissionId)) {
                refuseUnlessRetired(permissionId, alreadyHeld);
                continue;
            }
            if (!alreadyHeld && performerRole != null && !RoleAuthorization.roleGrants(performerRole, permissionId)) {
                throw new ForbiddenException(NOT_GRANTABLE_MESSAGE + permissionId);
            }
            granted.add(permissionId);
        }
        return List.copyOf(granted);
    }

    private static void refuseUnlessRetired(String permissionId, boolean alreadyHeld) {
        if (alreadyHeld) {
            return;
        }
        if (PermissionService.isSuperAdminOnly(permissionId)) {
            throw new ForbiddenException(SUPER_ADMIN_ONLY_MESSAGE + permissionId);
        }
        throw new ValidationException(UNKNOWN_PERMISSION_MESSAGE);
    }
}
