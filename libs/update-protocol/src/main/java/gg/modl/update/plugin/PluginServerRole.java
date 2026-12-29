package gg.modl.update.plugin;

import org.jspecify.annotations.Nullable;

public enum PluginServerRole {
    CORE,
    MEMBER;

    public static @Nullable PluginServerRole fromHeader(@Nullable String value) {
        for (PluginServerRole role : values()) {
            if (role.name().equals(value)) {
                return role;
            }
        }
        return null;
    }
}
