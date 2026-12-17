package gg.modl.minecraft.neoforge.adapter.features;

import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import gg.modl.minecraft.neoforge.adapter.ServerPlayers;
import gg.modl.minecraft.neoforge.adapter.compat.GuardEvents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class NeoForgeWorldGuards {
    private NeoForgeWorldGuards() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsUseItem(player, event.getHand())) event.setCanceled(true);
        });
        bus.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseBlock(player, event.getLevel(), event.getHand(), event.getPos())) {
                event.setCanceled(true);
            }
        });
        bus.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsBlockChange(player)) event.setCanceled(true);
        });
        bus.addListener(AttackEntityEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsAttack(player)) event.setCanceled(true);
        });
        bus.addListener(LivingIncomingDamageEvent.class, event -> {
            if (!WorldGuards.allowsDamage(event.getEntity(), event.getSource())) event.setCanceled(true);
        });
        bus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> ServerPlayers.ifServerPlayer(event.getEntity(), WorldGuards::respawned));
        GuardEvents.register(bus);
    }
}
