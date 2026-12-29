package gg.modl.minecraft.neoforge.adapter.compat;

import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

public final class GuardEvents {
    private GuardEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(BreakBlockEvent.class, event -> {
            if (event.getPlayer() instanceof ServerPlayer player && !WorldGuards.allowsBlockChange(player)) event.setCanceled(true);
        });
        bus.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseEntity(player, event.getHand(), event.getTarget(), event.getLocation() != null)) {
                event.setCanceled(true);
            }
        });
    }
}
