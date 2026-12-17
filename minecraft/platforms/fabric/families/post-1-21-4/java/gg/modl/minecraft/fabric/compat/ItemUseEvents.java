package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

public final class ItemUseEvents {
    private ItemUseEvents() {
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            boolean refused = player instanceof ServerPlayer serverPlayer && !WorldGuards.allowsUseItem(serverPlayer, hand);
            return refused ? InteractionResult.FAIL : InteractionResult.PASS;
        });
    }
}
