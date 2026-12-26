package gg.modl.backend.staff.data;

import org.jspecify.annotations.Nullable;

public record MinecraftAssignment(@Nullable String uuid, @Nullable String username, boolean confirmed) {
    public static MinecraftAssignment none() {
        return new MinecraftAssignment(null, null, false);
    }
}
