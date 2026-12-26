package gg.modl.backend.role.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.role.service.RoleAuthorization.PerformerAuthority;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public final class StaffRights {
    private static final Refusal NO_AUTHORITY = new Refusal(RoleAuthorization.NO_AUTHORITY_MESSAGE, null);
    private static final Refusal SUPER_ADMIN_ROLE = new Refusal("You do not have authority to grant this role", null);
    private static final Refusal HIGHER_AUTHORITY = new Refusal(RoleAuthorization.HIGHER_AUTHORITY_MESSAGE, null);
    private static final Refusal PROTECTED_OWNER = new Refusal("Cannot modify the server administrator", null);

    private final Server server;
    private final boolean superAdmin;
    private final @Nullable StaffRole performerRole;
    private final List<StaffRole> rolesByRank;
    private final List<String> grantablePermissionIds;

    StaffRights(Server server, PerformerAuthority performer, List<StaffRole> rolesByRank, List<String> grantablePermissionIds) {
        this.server = server;
        this.superAdmin = performer.superAdmin();
        this.rolesByRank = rolesByRank;
        this.grantablePermissionIds = grantablePermissionIds;
        this.performerRole = performer.identified() ? roleWithId(performer.roleId()).orElse(null) : null;
    }

    public boolean mayActOn(Staff target) {
        return refusalToActOn(target).isEmpty();
    }

    public boolean mayAssignMinecraftPlayer(Staff target) {
        return refusalToAssignMinecraftPlayer(target).isEmpty();
    }

    public boolean mayGrant(@Nullable String roleId) {
        return roleWithId(roleId).filter(role -> refusalToGrant(role).isEmpty()).isPresent();
    }

    public boolean mayRevokeInvitation(@Nullable String invitedRoleId) {
        return refusalToRevokeInvitation(invitedRoleId).isEmpty();
    }

    public List<StaffRole> grantableRoles() {
        return rolesByRank.stream().filter(role -> refusalToGrant(role).isEmpty()).toList();
    }

    void requireActOn(Staff target) {
        throwIfPresent(refusalToActOn(target));
    }

    void requireAssignMinecraftPlayer(Staff target) {
        throwIfPresent(refusalToAssignMinecraftPlayer(target));
    }

    void requireGrant(StaffRole role) {
        throwIfPresent(refusalToGrant(role));
    }

    void requireRevokeInvitation(@Nullable String invitedRoleId) {
        throwIfPresent(refusalToRevokeInvitation(invitedRoleId));
    }

    private Optional<Refusal> refusalToActOn(Staff target) {
        if (RoleAuthorization.isSuperAdminEmail(server, target.getEmail())) {
            return Optional.of(PROTECTED_OWNER);
        }
        return refusalByRole(performing -> roleWithId(target.getRoleId())
            .map(role -> refusalByRank(performing, role))
            .orElseGet(() -> Optional.of(HIGHER_AUTHORITY)));
    }

    private Optional<Refusal> refusalToAssignMinecraftPlayer(Staff target) {
        if (superAdmin) {
            return Optional.empty();
        }
        return refusalToActOn(target)
            .or(() -> roleWithId(target.getRoleId()).flatMap(this::refusalToGrant));
    }

    private Optional<Refusal> refusalToGrant(StaffRole role) {
        if (RoleAuthorization.isSuperAdminRole(role)) {
            return Optional.of(SUPER_ADMIN_ROLE);
        }
        return refusalByRole(performing -> refusalByRank(performing, role).or(() -> refusalByPermissions(performing, role)));
    }

    private Optional<Refusal> refusalToRevokeInvitation(@Nullable String invitedRoleId) {
        return refusalByRole(performing -> roleWithId(invitedRoleId).flatMap(role -> refusalByRank(performing, role)));
    }

    private Optional<Refusal> refusalByRole(Function<StaffRole, Optional<Refusal>> rule) {
        if (superAdmin) {
            return Optional.empty();
        }
        return performerRole == null ? Optional.of(NO_AUTHORITY) : rule.apply(performerRole);
    }

    private static Optional<Refusal> refusalByRank(StaffRole performing, StaffRole role) {
        return RoleAuthorization.outranks(performing, role) ? Optional.empty() : Optional.of(HIGHER_AUTHORITY);
    }

    private Optional<Refusal> refusalByPermissions(StaffRole performing, StaffRole role) {
        return grantablePermissionIds.stream()
            .filter(permissionId -> RoleAuthorization.roleGrants(role, permissionId))
            .filter(permissionId -> !RoleAuthorization.roleGrants(performing, permissionId))
            .findFirst()
            .map(missing -> new Refusal("Your role does not have the permission " + missing, RoleErrors.PERMISSION_NOT_HELD));
    }

    private Optional<StaffRole> roleWithId(@Nullable String roleId) {
        return rolesByRank.stream().filter(role -> role.getId().equals(roleId)).findFirst();
    }

    private static void throwIfPresent(Optional<Refusal> refusal) {
        refusal.ifPresent(reason -> {
            throw reason.toException();
        });
    }

    private record Refusal(String message, @Nullable String code) {
        ForbiddenException toException() {
            return code == null ? new ForbiddenException(message) : new ForbiddenException(message, code);
        }
    }
}
