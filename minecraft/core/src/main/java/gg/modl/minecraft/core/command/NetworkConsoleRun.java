package gg.modl.minecraft.core.command;

import java.util.concurrent.atomic.AtomicBoolean;

public final class NetworkConsoleRun {
    private final AtomicBoolean refused = new AtomicBoolean();

    public void refuse() {
        refused.set(true);
    }

    public boolean isRefused() {
        return refused.get();
    }
}
