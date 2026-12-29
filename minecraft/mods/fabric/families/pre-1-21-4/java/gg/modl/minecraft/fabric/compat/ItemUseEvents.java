package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;

public final class ItemUseEvents {
    private ItemUseEvents() {
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            if (player instanceof ServerPlayer serverPlayer && !WorldGuards.allowsUseItem(serverPlayer, hand)) {
                return InteractionResultHolder.fail(held);
            }
            return InteractionResultHolder.pass(held);
        });
    }
}
