package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.SharedConstants;

public final class GameDataVersion {
    private GameDataVersion() {
    }

    public static int current() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }
}
