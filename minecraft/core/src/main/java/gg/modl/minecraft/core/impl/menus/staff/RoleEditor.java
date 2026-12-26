package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RoleEditor {
    public enum Lock { NONE, OWN_ROLE, HIGHER_RANK }

    private static final int UNRANKED = Integer.MAX_VALUE;

    private final UUID viewer;
    private final boolean superAdmin;
    private final @Nullable String roleName;
    private final Map<String, RoleListMenu.Role> roles;

    private RoleEditor(UUID viewer, boolean superAdmin, @Nullable String roleName, Map<String, RoleListMenu.Role> roles) {
        this.viewer = viewer;
        this.superAdmin = superAdmin;
        this.roleName = roleName;
        this.roles = roles;
    }

    public static RoleEditor unranked(UUID viewer) {
        return new RoleEditor(viewer, false, null, Collections.<String, RoleListMenu.Role>emptyMap());
    }

    public static RoleEditor of(UUID viewer, Collection<RoleListMenu.Role> roles) {
        return of(viewer, PluginServices.cache().getStaffRole(viewer), roles);
    }

    public static RoleEditor of(UUID viewer, @Nullable String roleName, Collection<RoleListMenu.Role> roles) {
        Map<String, RoleListMenu.Role> rolesByName = new HashMap<>();
        for (RoleListMenu.Role role : roles) rolesByName.put(role.getName(), role);
        return new RoleEditor(viewer, PluginServices.cache().hasPermission(viewer, Permissions.ADMIN), roleName, rolesByName);
    }

    public Lock lockOf(RoleListMenu.Role role) {
        if (superAdmin) return Lock.NONE;
        if (roleName != null && roleName.equals(role.getName())) return Lock.OWN_ROLE;
        return outranks(role.getOrder()) ? Lock.NONE : Lock.HIGHER_RANK;
    }

    public boolean mayEdit(RoleListMenu.Role role) {
        return lockOf(role) == Lock.NONE;
    }

    public boolean outranks(@Nullable String role) {
        return superAdmin || outranks(rankOf(role));
    }

    public List<String> assignable(Collection<String> roleNames) {
        List<String> assignable = new ArrayList<>();
        for (String name : roleNames) {
            if (superAdmin || (outranks(name) && holdsEveryPermissionOf(roles.get(name)))) assignable.add(name);
        }
        return assignable;
    }

    private boolean holdsEveryPermissionOf(RoleListMenu.@Nullable Role role) {
        return role != null && role.getPermissions().stream().allMatch(this::canGrant);
    }

    public boolean canGrant(String permission) {
        return PluginServices.cache().hasPermission(viewer, permission);
    }

    private boolean outranks(int order) {
        return rankOf(roleName) < order;
    }

    private int rankOf(@Nullable String role) {
        if (role == null) return UNRANKED;
        RoleListMenu.Role listed = roles.get(role);
        return listed == null ? UNRANKED : listed.getOrder();
    }
}
