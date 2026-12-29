package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateTarget;
import org.jspecify.annotations.Nullable;

final class UpdateTargets {
    private @Nullable PluginUpdateTarget current;
    private boolean pushedLive;

    synchronized boolean answered(PluginUpdateTarget next) {
        return !pushedLive && change(next);
    }

    synchronized boolean pushed(PluginUpdateTarget next) {
        pushedLive = true;
        return change(next);
    }

    synchronized void linkLost() {
        pushedLive = false;
    }

    synchronized @Nullable PluginUpdateTarget current() {
        return current;
    }

    private boolean change(PluginUpdateTarget next) {
        if (next.equals(current)) return false;
        current = next;
        return true;
    }
}
