package gg.modl.minecraft.modded.adapter;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

public final class GameBootstrap {
    private GameBootstrap() {
    }

    public static void run() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
}
