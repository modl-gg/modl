package gg.modl.minecraft.fabric.compat;

import net.minecraft.SharedConstants;

public final class GameDataVersion {
    private GameDataVersion() {
    }

    public static int current() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }
}
