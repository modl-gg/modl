package gg.modl.minecraft.spigot.boot;

import gg.modl.minecraft.features.member.FeaturesLifecycle;
import gg.modl.minecraft.spigot.features.ServerFeaturesComponent;
import org.jspecify.annotations.Nullable;

public final class PolarHookLatch implements FeaturesLifecycle<ServerFeaturesComponent> {
    private @Nullable ServerFeaturesComponent runningFeatures;
    private boolean polarEnabled;

    public synchronized void polarEnabled() {
        polarEnabled = true;
        ServerFeaturesComponent features = runningFeatures;
        if (features != null) features.anticheatLoaded();
    }

    @Override
    public synchronized void started(ServerFeaturesComponent features) {
        runningFeatures = features;
        if (polarEnabled) features.anticheatLoaded();
    }

    @Override
    public synchronized void stopped() {
        runningFeatures = null;
    }
}
