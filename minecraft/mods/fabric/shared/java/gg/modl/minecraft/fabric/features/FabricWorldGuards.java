package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.compat.ItemUseEvents;
import gg.modl.minecraft.modded.adapter.features.WorldGuards;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

public final class FabricWorldGuards {
    private FabricWorldGuards() {
    }

    public static void register() {
        ItemUseEvents.register();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> !(player instanceof ServerPlayer serverPlayer)
                ? InteractionResult.PASS : result(WorldGuards.allowsUseBlock(serverPlayer, level, hand, hit.getBlockPos())));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> !(player instanceof ServerPlayer serverPlayer)
                ? InteractionResult.PASS : result(WorldGuards.allowsUseEntity(serverPlayer, hand, entity, hit != null)));
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> !(player instanceof ServerPlayer serverPlayer)
                ? InteractionResult.PASS : result(WorldGuards.allowsAttack(serverPlayer)));
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> !(player instanceof ServerPlayer serverPlayer)
                ? InteractionResult.PASS : result(WorldGuards.allowsBlockChange(serverPlayer)));
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, block) ->
                !(player instanceof ServerPlayer serverPlayer) || WorldGuards.allowsBlockChange(serverPlayer));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> WorldGuards.allowsDamage(entity, source));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, respawned, alive) -> WorldGuards.respawned(respawned));
    }

    private static InteractionResult result(boolean allowed) {
        return allowed ? InteractionResult.PASS : InteractionResult.FAIL;
    }
}
