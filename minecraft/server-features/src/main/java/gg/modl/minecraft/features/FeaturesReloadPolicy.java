package gg.modl.minecraft.features;

import gg.modl.minecraft.core.command.CommandOrigin;

import java.util.function.BooleanSupplier;

public final class FeaturesReloadPolicy {
    private FeaturesReloadPolicy() {
    }

    public static boolean admits(CommandOrigin origin, BooleanSupplier holdsReloadRight) {
        return origin.isDirect() && holdsReloadRight.getAsBoolean();
    }
}
