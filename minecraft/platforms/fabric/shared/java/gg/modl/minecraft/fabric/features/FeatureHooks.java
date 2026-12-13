package gg.modl.minecraft.fabric.features;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

public final class FeatureHooks {
    private static final String ADVANCEMENT_MESSAGE = "chat.type.advancement.";

    private static @Nullable ServerPlayer awarding;

    private FeatureHooks() {
    }

    private static @Nullable PlayerGuards guards() {
        FabricServerFeatures features = FabricServerFeatures.active();
        return features == null ? null : features.guards();
    }

    public static boolean hides(ServerPlayer viewer, Entity entity) {
        PlayerGuards guards = guards();
        return guards != null && entity instanceof ServerPlayer && guards.hides(viewer.getUUID(), entity.getUUID());
    }

    public static boolean allowsPickup(Player player) {
        PlayerGuards guards = guards();
        return guards == null || !guards.isRestricted(player.getUUID());
    }

    public static boolean allowsDeathDrops(Player player) {
        PlayerGuards guards = guards();
        return guards == null || !guards.holdsBelongings(player.getUUID());
    }

    public static boolean allowsTargeting(LivingEntity target) {
        PlayerGuards guards = guards();
        return guards == null || !(target instanceof ServerPlayer) || !guards.isVanished(target.getUUID());
    }

    public static boolean allowsInventoryChange(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards == null || !guards.locksInventory(player.getUUID());
    }

    public static boolean allowsItemDrop(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards == null || !(guards.isFrozen(player.getUUID()) || guards.holdsBelongings(player.getUUID()));
    }

    public static boolean silencesJoin(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards != null && guards.arrivesVanished(player.getUUID());
    }

    public static boolean silencesQuit(ServerPlayer player) {
        FabricServerFeatures features = FabricServerFeatures.active();
        return features != null && features.leftSilently(player.getUUID());
    }

    public static void awarding(@Nullable ServerPlayer player) {
        awarding = player;
    }

    public static boolean allowsGameMessage(Component message) {
        ServerPlayer player = awarding;
        if (player == null) return true;
        if (!(message.getContents() instanceof TranslatableContents translatable)) return true;
        if (!translatable.getKey().startsWith(ADVANCEMENT_MESSAGE)) return true;
        PlayerGuards guards = guards();
        return guards == null || guards.announcesAdvancements(player.getUUID());
    }
}
