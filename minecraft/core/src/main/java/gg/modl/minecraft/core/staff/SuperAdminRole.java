package gg.modl.minecraft.core.staff;

import org.jspecify.annotations.Nullable;

public final class SuperAdminRole {
    public static final String ID = "super-admin";
    private static final String NAME_BEFORE_ROLE_IDS = "Super Admin";

    private SuperAdminRole() {
    }

    public static boolean is(@Nullable String roleId, @Nullable String roleName) {
        if (roleId != null && !roleId.isEmpty()) return ID.equals(roleId);
        return NAME_BEFORE_ROLE_IDS.equalsIgnoreCase(roleName);
    }
}
