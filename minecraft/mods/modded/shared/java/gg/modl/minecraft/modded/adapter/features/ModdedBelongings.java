package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.staffmode.custody.Belongings;
import gg.modl.minecraft.features.staffmode.custody.BelongingsException;
import gg.modl.minecraft.features.staffmode.custody.BelongingsPort;
import gg.modl.minecraft.features.staffmode.custody.Vitals;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.compat.EntityTags;
import gg.modl.minecraft.modded.adapter.compat.GameDataVersion;
import gg.modl.minecraft.modded.adapter.compat.ItemCodec;
import gg.modl.minecraft.modded.adapter.mixin.FoodDataAccess;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class ModdedBelongings implements BelongingsPort {
    private static final String MARK_KIND = "entity-tag";
    private static final String MARK_PREFIX = "modl_custody_";
    private static final int HEADER_LINES = 4;
    private static final String EMPTY_SLOT = "";
    private static final int MAX_SLOTS = 256;

    private final ModdedServer server;

    ModdedBelongings(ModdedServer server) {
        this.server = server;
    }

    @Override
    public String markKind() {
        return MARK_KIND;
    }

    @Override
    public Optional<UUID> custodyMark(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player == null) throw new IllegalStateException(uuid + " is not online");
        return markOf(player);
    }

    private static Optional<UUID> markOf(ServerPlayer player) {
        for (String tag : EntityTags.of(player)) {
            if (!tag.startsWith(MARK_PREFIX)) continue;
            try {
                return Optional.of(UUID.fromString(tag.substring(MARK_PREFIX.length())));
            } catch (IllegalArgumentException malformed) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    @Override
    public void clearMark(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        if (player != null) clearMark(player);
    }

    private static void clearMark(ServerPlayer player) {
        for (String tag : new ArrayList<>(EntityTags.of(player))) {
            if (tag.startsWith(MARK_PREFIX)) player.removeTag(tag);
        }
    }

    @Override
    public boolean isAlive(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player != null && player.isAlive() && player.getHealth() > 0;
    }

    @Override
    public boolean hasSavedPlayerData(UUID uuid) {
        ServerPlayer player = server.player(uuid);
        return player == null || player.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) > 0;
    }

    @Override
    public Belongings capture(UUID uuid) throws BelongingsException {
        ServerPlayer player = online(uuid);
        player.closeContainer();
        if (!player.containerMenu.getCarried().isEmpty()) throw new BelongingsException("An item is still on the cursor");
        Inventory inventory = player.getInventory();
        GameType mode = player.gameMode.getGameModeForPlayer();
        Vitals vitals = vitalsOf(player).validated();
        List<ItemStack> items = new ArrayList<>(inventory.getContainerSize());
        StringBuilder text = new StringBuilder(Integer.toString(GameDataVersion.current())).append('\n')
                .append(mode.name()).append('\n')
                .append(vitals.write()).append('\n')
                .append(inventory.getContainerSize());
        MinecraftServer running = running();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack item = inventory.getItem(slot).copy();
            items.add(item);
            text.append('\n').append(encode(item, running));
        }
        return new Captured(Collections.unmodifiableList(items), mode, vitals, text.toString());
    }

    @Override
    public Belongings decode(String encoded) throws BelongingsException {
        String[] lines = encoded.split("\n", -1);
        if (lines.length < HEADER_LINES) throw new BelongingsException("The saved belongings are cut off");
        int dataVersion;
        GameType mode;
        int slots;
        try {
            dataVersion = Integer.parseInt(lines[0]);
            mode = GameType.valueOf(lines[1]);
            slots = Integer.parseInt(lines[3]);
        } catch (IllegalArgumentException failure) {
            throw new BelongingsException("Could not read the saved belongings", failure);
        }
        if (slots < 0 || slots > MAX_SLOTS || lines.length != HEADER_LINES + slots) {
            throw new BelongingsException("The saved belongings have the wrong number of slots");
        }
        Vitals vitals = Vitals.read(lines[2]);
        MinecraftServer running = running();
        List<ItemStack> items = new ArrayList<>(slots);
        for (int slot = 0; slot < slots; slot++) items.add(decode(lines[HEADER_LINES + slot], dataVersion, running));
        return new Captured(Collections.unmodifiableList(items), mode, vitals, encoded);
    }

    @Override
    public boolean isUnchanged(UUID uuid, Belongings captured) {
        ServerPlayer player = server.player(uuid);
        if (player == null) return false;
        player.closeContainer();
        Captured expected = (Captured) captured;
        Inventory inventory = player.getInventory();
        if (!player.containerMenu.getCarried().isEmpty()) return false;
        if (player.gameMode.getGameModeForPlayer() != expected.mode) return false;
        if (!expected.vitals.hasSameExperienceAs(vitalsOf(player))) return false;
        if (inventory.getContainerSize() != expected.items.size()) return false;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!ItemStack.matches(expected.items.get(slot), inventory.getItem(slot))) return false;
        }
        return true;
    }

    @Override
    public void takeAway(UUID uuid, UUID custody) throws BelongingsException {
        ServerPlayer player = online(uuid);
        clearMark(player);
        player.addTag(MARK_PREFIX + custody);
        if (!Optional.of(custody).equals(markOf(player))) {
            clearMark(player);
            throw new BelongingsException("The custody mark did not stick to the player data");
        }
        player.getInventory().clearContent();
    }

    @Override
    public void giveBack(UUID uuid, Belongings belongings) throws BelongingsException {
        ServerPlayer player = online(uuid);
        Captured saved = (Captured) belongings;
        Inventory inventory = player.getInventory();
        for (int slot = inventory.getContainerSize(); slot < saved.items.size(); slot++) {
            if (!saved.items.get(slot).isEmpty()) {
                throw new BelongingsException("This server has fewer inventory slots than the saved belongings");
            }
        }
        player.setGameMode(saved.mode);
        if (player.gameMode.getGameModeForPlayer() != saved.mode) {
            throw new BelongingsException("The change back to " + saved.mode.name() + " was refused");
        }
        player.closeContainer();
        player.containerMenu.setCarried(ItemStack.EMPTY);
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, slot < saved.items.size() ? saved.items.get(slot).copy() : ItemStack.EMPTY);
        }
        apply(saved.vitals, player);
        clearMark(player);
    }

    @Override
    public void leaveCreative(UUID uuid, @Nullable String recordedGameMode) {
        ServerPlayer player = server.player(uuid);
        if (player == null || player.gameMode.getGameModeForPlayer() != GameType.CREATIVE) return;
        player.setGameMode(gameTypeNamed(recordedGameMode).orElseGet(this::defaultGameType));
    }

    private GameType defaultGameType() {
        MinecraftServer running = server.current();
        return running == null ? GameType.SURVIVAL : running.getDefaultGameType();
    }

    private static Optional<GameType> gameTypeNamed(@Nullable String name) {
        for (GameType type : GameType.values()) {
            if (type.name().equals(name)) return Optional.of(type);
        }
        return Optional.empty();
    }

    private static Vitals vitalsOf(ServerPlayer player) {
        FoodData food = player.getFoodData();
        return Vitals.of(player.totalExperience, player.experienceLevel, player.experienceProgress, player.getHealth(),
                food.getFoodLevel(), food.getSaturationLevel(), ((FoodDataAccess) food).modl$exhaustion());
    }

    private static void apply(Vitals vitals, ServerPlayer player) {
        player.totalExperience = vitals.getTotalExperience();
        player.experienceLevel = vitals.getLevel();
        player.experienceProgress = vitals.getExperience();
        player.setHealth((float) Math.min(vitals.getHealth(), player.getMaxHealth()));
        FoodData food = player.getFoodData();
        food.setFoodLevel(vitals.getFoodLevel());
        food.setSaturation(vitals.getSaturation());
        ((FoodDataAccess) food).modl$setExhaustion(vitals.getExhaustion());
        player.connection.send(experiencePacket(player));
    }

    private static ClientboundSetExperiencePacket experiencePacket(ServerPlayer player) {
        return new ClientboundSetExperiencePacket(player.experienceProgress,
                player.totalExperience, player.experienceLevel);
    }

    private static String encode(ItemStack item, MinecraftServer running) throws BelongingsException {
        if (item.isEmpty()) return EMPTY_SLOT;
        try {
            return ItemCodec.encode(item, running.registryAccess());
        } catch (IOException | IllegalStateException failure) {
            throw new BelongingsException("Could not save an item", failure);
        }
    }

    private static ItemStack decode(String text, int dataVersion, MinecraftServer running) throws BelongingsException {
        if (text.equals(EMPTY_SLOT)) return ItemStack.EMPTY;
        try {
            return ItemCodec.decode(text, dataVersion, running.registryAccess());
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            throw new BelongingsException("Could not read a saved item", failure);
        }
    }

    private MinecraftServer running() throws BelongingsException {
        MinecraftServer running = server.current();
        if (running == null) throw new BelongingsException("The server is not running");
        return running;
    }

    private ServerPlayer online(UUID uuid) throws BelongingsException {
        ServerPlayer player = server.player(uuid);
        if (player == null) throw new BelongingsException(uuid + " is not online");
        return player;
    }

    private static final class Captured implements Belongings {
        private final List<ItemStack> items;
        private final GameType mode;
        private final Vitals vitals;
        private final String encoded;

        private Captured(List<ItemStack> items, GameType mode, Vitals vitals, String encoded) {
            this.items = items;
            this.mode = mode;
            this.vitals = vitals;
            this.encoded = encoded;
        }

        @Override
        public String encoded() {
            return encoded;
        }

        @Override
        public String gameMode() {
            return mode.name();
        }
    }
}
