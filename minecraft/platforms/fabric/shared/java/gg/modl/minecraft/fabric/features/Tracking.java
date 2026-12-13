package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.compat.Ids;
import gg.modl.minecraft.fabric.mixin.ChunkMapAccess;
import net.minecraft.server.level.ServerPlayer;

final class Tracking {
    private Tracking() {
    }

    static void refresh(ServerPlayer tracked, ServerPlayer viewer) {
        ChunkMapAccess chunkMap = (ChunkMapAccess) Ids.levelOf(tracked).getChunkSource().chunkMap;
        Object entry = chunkMap.modl$entityMap().get(tracked.getId());
        if (entry instanceof TrackedEntityHandle handle) handle.modl$refresh(viewer);
    }
}
