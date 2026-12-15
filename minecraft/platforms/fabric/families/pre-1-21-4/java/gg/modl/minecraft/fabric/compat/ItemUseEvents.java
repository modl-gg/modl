package gg.modl.minecraft.fabric.compat;

import gg.modl.minecraft.fabric.features.UseItemGuard;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;

public final class ItemUseEvents {
    private ItemUseEvents() {
    }

    public static void register(UseItemGuard guard) {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            if (player instanceof ServerPlayer serverPlayer && !guard.allows(serverPlayer, hand)) {
                return InteractionResultHolder.fail(held);
            }
            return InteractionResultHolder.pass(held);
        });
    }
}
