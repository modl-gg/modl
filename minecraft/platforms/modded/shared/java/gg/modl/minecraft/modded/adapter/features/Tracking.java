package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.mixin.ChunkMapAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

final class Tracking {
    private Tracking() {
    }

    static void refresh(ServerPlayer tracked, ServerPlayer viewer) {
        ServerLevel level = Ids.levelOf(tracked);
        if (Ids.levelOf(viewer) != level) return;
        ChunkMapAccess chunkMap = (ChunkMapAccess) level.getChunkSource().chunkMap;
        Object entry = chunkMap.modl$entityMap().get(tracked.getId());
        if (entry instanceof TrackedEntityHandle handle) handle.modl$refresh(viewer);
    }
}
