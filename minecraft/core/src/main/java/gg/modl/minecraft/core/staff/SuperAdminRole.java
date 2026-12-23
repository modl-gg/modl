package gg.modl.minecraft.core.staff;

import org.jspecify.annotations.Nullable;

public final class SuperAdminRole {
    private static final String NAME_BEFORE_THE_FLAG = "Super Admin";

    private SuperAdminRole() {
    }

    public static boolean is(@Nullable Boolean superAdmin, @Nullable String roleName) {
        if (superAdmin != null) return superAdmin;
        return NAME_BEFORE_THE_FLAG.equalsIgnoreCase(roleName);
    }
}
