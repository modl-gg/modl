package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.util.Scoped;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BooleanSupplier;

public final class FeatureHooks {
    private static final Scoped<ServerPlayer> AWARDING = new Scoped<>();

    private FeatureHooks() {
    }

    private static @Nullable PlayerGuards guards() {
        ModdedServerFeatures features = ModdedServerFeatures.active();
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

    public static boolean allowsTargeting(@Nullable Entity target) {
        return !isVanishedPlayer(target);
    }

    public static boolean ignoresBlockTriggers(Entity entity) {
        return isVanishedPlayer(entity);
    }

    private static boolean isVanishedPlayer(@Nullable Entity entity) {
        if (!(entity instanceof ServerPlayer player)) return false;
        PlayerGuards guards = guards();
        return guards != null && guards.isVanished(player.getUUID());
    }

    public static boolean allowsInventoryChange(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards == null || !guards.locksInventory(player.getUUID());
    }

    public static boolean allowsPlayerAction(ServerPlayer player, ServerboundPlayerActionPacket.Action action) {
        PlayerGuards guards = guards();
        return guards == null || guards.allowsAction(player.getUUID(), action);
    }

    public static boolean namesHiddenPlayer(Packet<?> packet) {
        if (!(packet instanceof ClientboundPlayerInfoUpdatePacket info)) return false;
        PlayerGuards guards = guards();
        return guards != null && ListedPlayers.namesHidden(guards, info);
    }

    public static @Nullable Packet<?> playerInfoFor(ServerPlayer viewer, Packet<?> packet, PlayerList players) {
        if (!(packet instanceof ClientboundPlayerInfoUpdatePacket info)) return packet;
        PlayerGuards guards = guards();
        return guards == null ? packet : ListedPlayers.infoFor(guards, viewer, info, players);
    }

    public static List<ServerPlayer> listedFor(CommandSourceStack source, List<ServerPlayer> online) {
        PlayerGuards guards = guards();
        return guards == null || !(source.getEntity() instanceof ServerPlayer viewer)
                ? online : ListedPlayers.visibleTo(guards, viewer, online);
    }

    public static boolean silencesJoin(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards != null && guards.arrivesVanished(player.getUUID());
    }

    public static boolean silencesQuit(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards != null && guards.isVanished(player.getUUID());
    }

    public static boolean whileAwarding(ServerPlayer player, BooleanSupplier award) {
        return AWARDING.during(player, award);
    }

    public static boolean announcesAdvancement() {
        ServerPlayer awardee = AWARDING.current();
        if (awardee == null) return true;
        PlayerGuards guards = guards();
        return guards == null || guards.announcesAdvancements(awardee.getUUID());
    }
}
