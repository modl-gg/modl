package gg.modl.minecraft.fabric.features;

import net.minecraft.server.level.ServerPlayer;

public interface TrackedEntityHandle {
    void modl$refresh(ServerPlayer viewer);
}
