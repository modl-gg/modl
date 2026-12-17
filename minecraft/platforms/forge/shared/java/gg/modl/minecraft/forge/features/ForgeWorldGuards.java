package gg.modl.minecraft.forge.features;

import gg.modl.minecraft.forge.ForgeEvents;
import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;

public final class ForgeWorldGuards {
    private ForgeWorldGuards() {
    }

    public static void register() {
        ForgeEvents.on(PlayerInteractEvent.RightClickItem.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsUseItem(player, event.getHand())) event.setCanceled(true);
        });
        ForgeEvents.on(PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseBlock(player, event.getLevel(), event.getHand(), event.getPos())) {
                event.setCanceled(true);
            }
        });
        ForgeEvents.on(PlayerInteractEvent.LeftClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsBlockChange(player)) event.setCanceled(true);
        });
        ForgeEvents.on(PlayerInteractEvent.EntityInteract.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseEntity(player, event.getHand(), event.getTarget(), false)) {
                event.setCanceled(true);
            }
        });
        ForgeEvents.on(PlayerInteractEvent.EntityInteractSpecific.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player
                    && !WorldGuards.allowsUseEntity(player, event.getHand(), event.getTarget(), true)) {
                event.setCanceled(true);
            }
        });
        ForgeEvents.on(BlockEvent.BreakEvent.class, event -> {
            if (event.getPlayer() instanceof ServerPlayer player && !WorldGuards.allowsBlockChange(player)) event.setCanceled(true);
        });
        ForgeEvents.on(AttackEntityEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !WorldGuards.allowsAttack(player)) event.setCanceled(true);
        });
        ForgeEvents.on(LivingAttackEvent.class, event -> {
            if (!WorldGuards.allowsDamage(event.getEntity(), event.getSource())) event.setCanceled(true);
        });
        ForgeEvents.on(PlayerEvent.PlayerRespawnEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) WorldGuards.respawned(player);
        });
    }
}
