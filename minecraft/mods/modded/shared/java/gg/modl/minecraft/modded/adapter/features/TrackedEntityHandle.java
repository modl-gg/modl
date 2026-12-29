package gg.modl.minecraft.modded.adapter.features;

import net.minecraft.server.level.ServerPlayer;

public interface TrackedEntityHandle {
    void modl$refresh(ServerPlayer viewer);
}
