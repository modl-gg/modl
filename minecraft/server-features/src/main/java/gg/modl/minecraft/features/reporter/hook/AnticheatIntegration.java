package gg.modl.minecraft.features.reporter.hook;

import org.jspecify.annotations.Nullable;

public interface AnticheatIntegration {
    String name();

    boolean installed();

    @Nullable AnticheatAttachment attach(AnticheatFlagSink sink);
}
