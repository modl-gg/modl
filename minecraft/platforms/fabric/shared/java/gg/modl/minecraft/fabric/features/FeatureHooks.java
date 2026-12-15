package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.util.Scoped;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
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
    private static final String ADVANCEMENT_MESSAGE = "chat.type.advancement.";

    private static final Scoped<ServerPlayer> AWARDING = new Scoped<>();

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
        FabricServerFeatures features = FabricServerFeatures.active();
        return features != null && features.leftSilently(player.getUUID());
    }

    public static boolean whileAwarding(ServerPlayer player, BooleanSupplier award) {
        return AWARDING.during(player, award);
    }

    public static boolean allowsGameMessage(Component message) {
        ServerPlayer player = AWARDING.current();
        if (player == null) return true;
        if (!(message.getContents() instanceof TranslatableContents translatable)) return true;
        if (!translatable.getKey().startsWith(ADVANCEMENT_MESSAGE)) return true;
        PlayerGuards guards = guards();
        return guards == null || guards.announcesAdvancements(player.getUUID());
    }
}
