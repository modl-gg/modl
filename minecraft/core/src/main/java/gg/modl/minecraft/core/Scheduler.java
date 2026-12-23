package gg.modl.minecraft.core;

import java.util.UUID;

public interface Scheduler {
    void runOnMainThread(Runnable task);

    void runForPlayer(UUID player, Runnable task);
}
