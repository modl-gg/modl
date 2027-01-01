package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.TeleportOutcome;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.staffmode.ScoreboardContent;
import gg.modl.minecraft.features.staffmode.StaffGameMode;
import gg.modl.minecraft.features.staffmode.StaffModeOps;
import gg.modl.minecraft.features.staffmode.StartingLocation;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.compat.Pings;
import gg.modl.minecraft.modded.adapter.compat.Profiles;
import gg.modl.minecraft.modded.adapter.compat.StaffItems;
import gg.modl.minecraft.modded.adapter.compat.Teleports;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

final class ModdedStaffModeOps implements StaffModeOps {
    private static final int TARGET_INVENTORY_SIZE = 54;

    private final ModdedServer server;
    private final PluginLogger logger;
    private final FeaturesLocaleManager localeManager;
    private final Visibility visibility;
    private final Sidebar sidebar;

    ModdedStaffModeOps(ModdedServer server, PluginLogger logger, FeaturesLocaleManager localeManager,
                       Visibility visibility, Sidebar sidebar) {
        this.server = server;
        this.logger = logger;
        this.localeManager = localeManager;
        this.visibility = visibility;
        this.sidebar = sidebar;
    }

    @Override
    public boolean isOnline(UUID uuid) {
        return server.player(uuid) != null;
    }

    @Override
    public boolean isConnected(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player != null && player.connection.isAcceptingMessages();
    }

    @Override
    public @Nullable String playerName(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player == null ? null : Profiles.name(player.getGameProfile());
    }

    @Override
    public Set<UUID> onlinePlayerUuids() {
        Set<UUID> uuids = new HashSet<>();
        for (ServerPlayer player : server.players()) uuids.add(player.getUUID());
        return uuids;
    }

    @Override
    public int onlinePlayerCount() {
        return server.onlineCount();
    }

    @Override
    public int maxPlayerCount() {
        MinecraftServer running = server.current();
        return running == null ? 0 : running.getPlayerList().getMaxPlayers();
    }

    @Override
    public int playerPing(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player == null ? -1 : Pings.of(player);
    }

    @Override
    public double playerHealth(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player == null ? 0 : player.getHealth();
    }

    @Override
    public void clearInventory(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player != null) player.getInventory().clearContent();
    }

    @Override
    public void setGameMode(UUID uuid, StaffGameMode mode) {
        ServerPlayer player = server.player(uuid);
        if (player != null) player.setGameMode(mode == StaffGameMode.CREATIVE ? GameType.CREATIVE : GameType.SURVIVAL);
    }

    @Override
    public void setHotbarSlot(UUID uuid, int slot, String materialId, ChatText displayName, List<ChatText> lore) {
        ServerPlayer player = server.player(uuid);
        if (player == null) return;
        List<Component> loreLines = new ArrayList<>();
        for (ChatText line : lore) loreLines.add(ModdedText.colored(line));
        ItemStack item = StaffItems.create(materialId, ModdedText.colored(displayName), loreLines,
                warning -> logger.warning("[staff-mode] " + warning));
        Inventory inventory = player.getInventory();
        inventory.setItem(slot, item);
    }

    @Override
    public Optional<StartingLocation> currentLocation(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player == null) return Optional.empty();
        return Optional.of(new StartingLocation(LevelIds.uuidOf(Ids.levelId(player.level())), player.getX(), player.getY(),
                player.getZ(), player.getYRot(), player.getXRot()));
    }

    @Override
    public boolean canReturnTo(StartingLocation location) {
        return level(location.getWorldId()) != null;
    }

    @Override
    public CompletableFuture<TeleportOutcome> teleportToStartingLocation(UUID uuid, StartingLocation location) {
        CompletableFuture<TeleportOutcome> outcome = new CompletableFuture<>();
        server.execute(() -> {
            ServerPlayer player = server.player(uuid);
            ServerLevel level = level(location.getWorldId());
            if (player == null || level == null) {
                outcome.complete(TeleportOutcome.FAILED);
                return;
            }
            boolean moved = Teleports.teleport(player, level, location.getX(), location.getY(), location.getZ(),
                    location.getYaw(), location.getPitch());
            outcome.complete(moved ? TeleportOutcome.MOVED : TeleportOutcome.REFUSED);
        });
        return outcome;
    }

    @Override
    public void reportRefusedReturn(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player != null) logger.warning("[server-features] Teleport of " + Profiles.name(player.getGameProfile()) + " was refused");
    }

    @Override
    public void hidePlayer(UUID viewerUuid, UUID hiddenUuid) {
        visibility.hide(viewerUuid, hiddenUuid);
        server.execute(() -> {
            ServerPlayer viewer = server.player(viewerUuid);
            ServerPlayer hidden = server.player(hiddenUuid);
            if (viewer == null || hidden == null) return;
            Tracking.refresh(hidden, viewer);
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(Collections.singletonList(hiddenUuid)));
        });
    }

    @Override
    public void showPlayer(UUID viewerUuid, UUID shownUuid) {
        if (!visibility.show(viewerUuid, shownUuid)) return;
        server.execute(() -> {
            ServerPlayer viewer = server.player(viewerUuid);
            ServerPlayer shown = server.player(shownUuid);
            if (viewer == null || shown == null) return;
            viewer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(Collections.singletonList(shown)));
            Tracking.refresh(shown, viewer);
        });
    }

    @Override
    public void teleportToPlayer(UUID uuid, UUID targetUuid) {
        server.execute(() -> {
            ServerPlayer player = server.player(uuid);
            ServerPlayer target = server.player(targetUuid);
            if (player == null || target == null) return;
            Teleports.teleport(player, Ids.levelOf(target), target.getX(), target.getY(), target.getZ(),
                    target.getYRot(), target.getXRot());
        });
    }

    @Override
    public void createScoreboard(UUID uuid, ScoreboardContent content) {
        ServerPlayer player = server.player(uuid);
        if (player != null) sidebar.show(player, content);
    }

    @Override
    public void updateScoreboard(UUID uuid, ScoreboardContent content) {
        ServerPlayer player = server.player(uuid);
        if (player != null) sidebar.update(player, content);
    }

    @Override
    public void removeScoreboard(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player != null) sidebar.hide(player);
    }

    @Override
    public void discardScoreboard(UUID uuid) {
        sidebar.forget(uuid);
    }

    @Override
    public void clearScoreboards() {
        sidebar.forgetAll();
    }

    @Override
    public void openTargetInventory(UUID viewerUuid, UUID targetUuid) {
        server.execute(() -> {
            ServerPlayer viewer = server.player(viewerUuid);
            ServerPlayer target = server.player(targetUuid);
            if (viewer == null || target == null) return;
            Inventory inventory = target.getInventory();
            List<ItemStack> snapshot = new ArrayList<>();
            for (int slot = 0; slot < Math.min(inventory.getContainerSize(), TARGET_INVENTORY_SIZE); slot++) {
                snapshot.add(inventory.getItem(slot));
            }
            ReadOnlyMenus.open(viewer, ModdedText.colored(localeManager.text(
                    "staff_mode.silent_container.inventory_title", mapOf("player", Profiles.name(target.getGameProfile())))),
                    snapshot);
        });
    }

    @Override
    public void sendMessage(UUID uuid, ChatText message) {
        ServerPlayer player = server.player(uuid);
        if (player != null) player.sendSystemMessage(ModdedText.colored(message));
    }

    private @Nullable ServerLevel level(UUID levelUuid) {
        MinecraftServer running = server.current();
        if (running == null) return null;
        for (ServerLevel level : running.getAllLevels()) {
            if (LevelIds.uuidOf(Ids.levelId(level)).equals(levelUuid)) return level;
        }
        return null;
    }
}
