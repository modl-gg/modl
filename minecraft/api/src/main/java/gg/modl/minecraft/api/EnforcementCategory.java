package gg.modl.minecraft.api;

import org.jspecify.annotations.Nullable;

public enum EnforcementCategory {
    BAN,
    MUTE;

    public static @Nullable EnforcementCategory fromWire(@Nullable String wire) {
        for (EnforcementCategory category : values()) {
            if (category.name().equals(wire)) return category;
        }
        return null;
    }
}
