package gg.modl.minecraft.modded.adapter.features;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

public final class WorldGuards {
    private WorldGuards() {
    }

    public static boolean allowsUseItem(ServerPlayer player, InteractionHand hand) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsUseItem(player, hand);
    }

    public static boolean allowsUseBlock(ServerPlayer player, Level level, InteractionHand hand, BlockPos pos) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsUseBlock(player, level, hand, pos);
    }

    public static boolean allowsUseEntity(ServerPlayer player, InteractionHand hand, Entity entity, boolean atPosition) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsUseEntity(player, hand, entity, atPosition);
    }

    public static boolean allowsAttack(ServerPlayer player) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsAttack(player);
    }

    public static boolean allowsBlockChange(ServerPlayer player) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsBlockChange(player);
    }

    public static boolean allowsDamage(LivingEntity victim, DamageSource source) {
        Interactions interactions = interactions();
        return interactions == null || interactions.allowsDamage(victim, source);
    }

    public static void respawned(ServerPlayer player) {
        ModdedServerFeatures.respawned(player);
    }

    private static @Nullable Interactions interactions() {
        ModdedServerFeatures features = ModdedServerFeatures.active();
        return features == null ? null : features.interactions();
    }
}
