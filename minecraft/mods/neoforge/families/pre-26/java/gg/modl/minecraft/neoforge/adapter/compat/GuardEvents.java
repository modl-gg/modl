package gg.modl.minecraft.neoforge.adapter.compat;

import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

public final class GuardEvents {
    private GuardEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(BlockEvent.BreakEvent.class, event -> {
            if (event.getPlayer() instanceof ServerPlayer player && !WorldGuards.allowsBlockChange(player)) event.setCanceled(true);
        });
        bus.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseEntity(player, event.getHand(), event.getTarget(), false)) {
                event.setCanceled(true);
            }
        });
        bus.addListener(PlayerInteractEvent.EntityInteractSpecific.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseEntity(player, event.getHand(), event.getTarget(), true)) {
                event.setCanceled(true);
            }
        });
    }
}
