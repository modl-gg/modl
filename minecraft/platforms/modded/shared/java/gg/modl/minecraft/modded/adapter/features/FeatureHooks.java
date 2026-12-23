package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.util.Scoped;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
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

    public static boolean allowsTargeting(LivingEntity target) {
        PlayerGuards guards = guards();
        return guards == null || !(target instanceof ServerPlayer) || !guards.isVanished(target.getUUID());
    }

    public static boolean allowsInventoryChange(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards == null || !guards.locksInventory(player.getUUID());
    }

    public static boolean allowsPlayerAction(ServerPlayer player, ServerboundPlayerActionPacket.Action action) {
        if (action == ServerboundPlayerActionPacket.Action.DROP_ITEM || action == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS) {
            return allowsItemDrop(player);
        }
        return action != ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND || allowsInventoryChange(player);
    }

    private static boolean allowsItemDrop(ServerPlayer player) {
        PlayerGuards guards = guards();
        return guards == null || !(guards.isFrozen(player.getUUID()) || guards.holdsBelongings(player.getUUID()));
    }

    public static @Nullable Packet<?> playerInfoFor(ServerPlayer viewer, Packet<?> packet, PlayerList players) {
        PlayerGuards guards = guards();
        if (guards == null || !(packet instanceof ClientboundPlayerInfoUpdatePacket info)) return packet;
        List<ServerPlayer> shown = new ArrayList<>();
        boolean hidesAny = false;
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : info.entries()) {
            if (guards.hiddenOnArrival(viewer.getUUID(), entry.profileId())) {
                hidesAny = true;
                continue;
            }
            @Nullable ServerPlayer listed = players.getPlayer(entry.profileId());
            if (listed != null) shown.add(listed);
        }
        if (!hidesAny) return packet;
        return shown.isEmpty() ? null : ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(shown);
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
