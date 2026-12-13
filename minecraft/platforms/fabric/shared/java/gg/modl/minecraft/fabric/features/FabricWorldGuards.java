package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.compat.ItemUseEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import org.jspecify.annotations.Nullable;

public final class FabricWorldGuards {
    private FabricWorldGuards() {
    }

    public static void register() {
        ItemUseEvents.register((player, hand) -> {
            Interactions interactions = interactions();
            return interactions == null || interactions.allowsUseItem(player, hand);
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            Interactions interactions = interactions();
            if (interactions == null || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
            return result(interactions.allowsUseBlock(serverPlayer, level, hand, hit.getBlockPos()));
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            Interactions interactions = interactions();
            if (interactions == null || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
            return result(interactions.allowsUseEntity(serverPlayer, hand, entity, hit != null));
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            Interactions interactions = interactions();
            if (interactions == null || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
            return result(interactions.allowsAttack(serverPlayer));
        });
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            Interactions interactions = interactions();
            if (interactions == null || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
            return result(interactions.allowsBlockChange(serverPlayer));
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, block) -> {
            Interactions interactions = interactions();
            return interactions == null || !(player instanceof ServerPlayer serverPlayer) || interactions.allowsBlockChange(serverPlayer);
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Interactions interactions = interactions();
            return interactions == null || interactions.allowsDamage(entity, source);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, respawned, alive) -> FabricServerFeatures.respawned(respawned));
        ServerMessageEvents.ALLOW_GAME_MESSAGE.register((server, message, overlay) -> FeatureHooks.allowsGameMessage(message));
    }

    private static InteractionResult result(boolean allowed) {
        return allowed ? InteractionResult.PASS : InteractionResult.FAIL;
    }

    private static @Nullable Interactions interactions() {
        FabricServerFeatures features = FabricServerFeatures.active();
        return features == null ? null : features.interactions();
    }
}
