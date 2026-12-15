package gg.modl.minecraft.fabric.features;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

public interface UseItemGuard {
    boolean allows(ServerPlayer player, InteractionHand hand);
}
