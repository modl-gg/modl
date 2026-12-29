package gg.modl.minecraft.modded.adapter;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraftforge.network.NetworkHooks;

import java.util.Arrays;

public final class GameBootstrap {
    private static final String FORGE_NETWORK_INIT = NetworkHooks.class.getName();

    private GameBootstrap() {
    }

    public static void run() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError networkWithoutModLauncher) {
            if (!raisedByForgeNetworkInit(networkWithoutModLauncher)) throw networkWithoutModLauncher;
        }
        if (!BuiltInRegistries.REGISTRY.containsKey(Registries.ITEM.location())) {
            throw new IllegalStateException("the vanilla bootstrap did not complete before Forge's network setup");
        }
    }

    private static boolean raisedByForgeNetworkInit(Throwable failure) {
        return Arrays.stream(failure.getStackTrace()).anyMatch(frame -> frame.getClassName().equals(FORGE_NETWORK_INIT));
    }
}
