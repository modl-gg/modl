package gg.modl.minecraft.spigot.features.reporter.hook;

import org.jspecify.annotations.Nullable;

public class IntaveHook {
    private static @Nullable Boolean shouldUse = null;

    public static boolean shouldUseModernIntave() {
        if (shouldUse != null)
            return shouldUse;

        try {
            Class.forName("ac.intave.access.IntaveAccessor");
            shouldUse = true;
            return true;
        } catch (ClassNotFoundException e) {
            shouldUse = false;
            return false;
        }
    }
}
