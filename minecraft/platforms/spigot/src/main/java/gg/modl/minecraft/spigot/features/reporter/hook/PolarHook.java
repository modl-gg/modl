package gg.modl.minecraft.spigot.features.reporter.hook;

import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import org.jspecify.annotations.Nullable;

public final class PolarHook {
    public static final String NAME = "Polar";
    private static final String POLAR_API_CLASS = "top.polar.api.PolarApiAccessor";

    private PolarHook() {
    }

    public static boolean apiPresent() {
        try {
            Class.forName(POLAR_API_CLASS);
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    public static @Nullable AnticheatAttachment attach(AnticheatFlagSink sink) {
        return apiPresent() ? PolarAttachment.attach(sink) : null;
    }
}
