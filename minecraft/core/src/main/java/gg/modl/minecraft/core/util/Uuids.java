package gg.modl.minecraft.core.util;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class Uuids {
    private Uuids() {
    }

    public static @Nullable UUID parse(@Nullable String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
