package gg.modl.minecraft.modded.adapter;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.command.ModdedCommands;
import gg.modl.minecraft.modded.adapter.compat.Profiles;
import gg.modl.minecraft.modded.adapter.menu.ModdedMenus;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class ModdedPlatform implements Platform {
    private static final int NAME_DERIVED_UUID_VERSION = 3;

    private final ModdedServer server;
    private final ModdedCommands commands;
    private final ModdedMenus menus;
    private final PluginLogger logger;
    private final File dataFolder;
    private final String serverName;
    private final ModdedLoader loader;
    private final int configuredMaxPlayers;
    private final ProxyForwarding proxyForwarding;
    private volatile @Nullable StaffAudience staffAudience;

    public ModdedPlatform(ModdedServer server, ModdedCommands commands, ModdedMenus menus, PluginLogger logger,
                          File dataFolder, String serverName, ModdedLoader loader, int configuredMaxPlayers,
                          ProxyForwarding proxyForwarding) {
        this.server = server;
        this.commands = commands;
        this.menus = menus;
        this.logger = logger;
        this.dataFolder = dataFolder;
        this.serverName = serverName;
        this.loader = loader;
        this.configuredMaxPlayers = configuredMaxPlayers;
        this.proxyForwarding = proxyForwarding;
    }

    @Override
    public void broadcast(ChatText text) {
        Component message = ModdedText.colored(text);
        server.execute(() -> {
            MinecraftServer running = server.current();
            if (running == null) return;
            for (ServerPlayer player : players()) player.sendSystemMessage(message);
            running.sendSystemMessage(message);
        });
    }

    @Override
    public void clearChat(int lines) {
        Component blank = ModdedText.plain(PlatformMessaging.blankLines(lines));
        server.execute(() -> players().forEach(player -> player.sendSystemMessage(blank)));
    }

    @Override
    public void staffBroadcast(ChatText text) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffBroadcast(text, audience);
    }

    @Override
    public void staffBroadcast(ChatText text, StaffAudience audience) {
        sendToAudience(ModdedText.colored(text), audience);
    }

    private void sendToAudience(Component message, StaffAudience audience) {
        server.execute(() -> {
            for (ServerPlayer player : players()) {
                if (audience.includes(player.getUUID())) player.sendSystemMessage(message);
            }
        });
    }

    @Override
    public void sendMessage(UUID uuid, ChatText message) {
        ServerPlayer player = onlinePlayer(uuid);
        if (player != null) player.sendSystemMessage(ModdedText.colored(message));
    }

    @Override
    public void setStaffAudience(StaffAudience staffAudience) {
        this.staffAudience = staffAudience;
    }

    @Override
    public boolean isOnline(UUID uuid) {
        return onlinePlayer(uuid) != null;
    }

    @Override
    public @Nullable AbstractPlayer getAbstractPlayer(UUID uuid, boolean queryMojang) {
        ServerPlayer player = onlinePlayer(uuid);
        if (player != null) return toAbstractPlayer(player);
        MinecraftServer running = server.current();
        if (!queryMojang || running == null) return null;
        return Profiles.known(running, uuid);
    }

    @Override
    public @Nullable AbstractPlayer getAbstractPlayer(String username, boolean queryMojang) {
        MinecraftServer running = server.current();
        if (running == null) return null;
        ServerPlayer player = server.player(username);
        if (player != null) return toAbstractPlayer(player);
        return queryMojang ? Profiles.known(running, username) : null;
    }

    @Override
    public Collection<AbstractPlayer> getOnlinePlayers() {
        List<AbstractPlayer> online = new ArrayList<>();
        for (ServerPlayer player : players()) online.add(toAbstractPlayer(player));
        return online;
    }

    @Override
    public @Nullable AbstractPlayer getPlayer(UUID uuid) {
        return getAbstractPlayer(uuid, false);
    }

    @Override
    public @Nullable CirrusPlayerWrapper getPlayerWrapper(UUID uuid) {
        ServerPlayer player = onlinePlayer(uuid);
        return player == null ? null : menus.wrap(player);
    }

    @Override
    public boolean areMenusAvailable() {
        return menus.available();
    }

    @Override
    public int getMaxPlayers() {
        MinecraftServer running = server.current();
        return running == null ? configuredMaxPlayers : running.getPlayerList().getMaxPlayers();
    }

    @Override
    public Collection<ConnectedPlayer> getConnectedPlayers() {
        List<ConnectedPlayer> connected = new ArrayList<>();
        for (ServerPlayer player : players()) {
            connected.add(new ConnectedPlayer(player.getUUID(), Profiles.name(player.getGameProfile()),
                    player.getIpAddress(), connectionOf(player)));
        }
        return connected;
    }

    public static PlayerConnection connectionOf(ServerPlayer player) {
        return PlayerConnection.of(player.connection);
    }

    @Override
    public void kickPlayer(AbstractPlayer player, ChatText reason) {
        Component message = ModdedText.colored(reason);
        server.later(() -> {
            ServerPlayer online = onlinePlayer(player.getUuid());
            if (online != null) online.connection.disconnect(message);
        }, 1);
    }

    @Override
    public void kick(PlayerConnection connection, ChatText reason) {
        ServerGamePacketListenerImpl listener = connection.as(ServerGamePacketListenerImpl.class);
        if (listener == null) return;
        Component message = ModdedText.colored(reason);
        server.later(() -> listener.disconnect(message), 1);
    }

    @Override
    public @Nullable String getPlayerSkinTexture(UUID uuid) {
        ServerPlayer player = onlinePlayer(uuid);
        return player == null ? null : Profiles.textures(player.getGameProfile());
    }

    @Override
    public Lamp<? extends CommandActor> buildLamp(Consumer<Lamp.Builder<? extends CommandActor>> configurator) {
        return commands.buildLamp(configurator);
    }

    @Override
    public CommandActor networkConsoleActor(Lamp<? extends CommandActor> lamp, NetworkConsoleRun run) {
        return commands.networkConsoleActor(lamp, run);
    }

    @Override
    public void finalizeLampRegistration(Lamp<? extends CommandActor> lamp) {
        commands.register(lamp);
    }

    @Override
    public void unregisterCommands(Lamp<? extends CommandActor> lamp) {
        commands.unregister(lamp);
    }

    @Override
    public Collection<String> commandNames(String label) {
        return commands.namesOf(label);
    }

    @Override
    public void dispatchPlayerCommand(UUID uuid, String command) {
        server.execute(() -> {
            ServerPlayer player = onlinePlayer(uuid);
            MinecraftServer running = server.current();
            if (player != null && running != null) {
                running.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
            }
        });
    }

    @Override
    public void dispatchConsoleCommand(String command) {
        server.execute(() -> {
            MinecraftServer running = server.current();
            if (running != null) running.getCommands().performPrefixedCommand(ModdedServer.consoleSource(running), command);
        });
    }

    @Override
    public void runOnMainThread(Runnable task) {
        server.execute(task);
    }

    @Override
    public PluginLogger getLogger() {
        return logger;
    }

    @Override
    public void log(ChatText message) {
        logger.info(message.plainText());
    }

    @Override
    public String getServerVersion() {
        return loader.serverVersion();
    }

    @Override
    public String getPlatformType() {
        return loader.platformType().name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String getServerName() {
        return serverName;
    }

    @Override
    public File getDataFolder() {
        return dataFolder;
    }

    @Override
    public boolean isPluginEnabled(String name) {
        return loader.isLoaded(name);
    }

    @Override
    public boolean hostsServerFeatures() {
        return true;
    }

    @Override
    public boolean assignsOfflineUuids() {
        MinecraftServer running = server.current();
        return running != null && !running.usesAuthentication() && proxyForwarding == ProxyForwarding.NONE;
    }

    @Override
    public boolean isOnlineModeAuthenticated(UUID uuid) {
        if (uuid.version() == NAME_DERIVED_UUID_VERSION) return false;
        MinecraftServer running = server.current();
        return (running != null && running.usesAuthentication()) || proxyForwarding.forwardsIdentitiesVerifiedByASharedSecret();
    }

    private @Nullable ServerPlayer onlinePlayer(UUID uuid) {
        return server.player(uuid);
    }

    private List<ServerPlayer> players() {
        return server.players();
    }

    private static AbstractPlayer toAbstractPlayer(ServerPlayer player) {
        return new AbstractPlayer(player.getUUID(), Profiles.name(player.getGameProfile()), player.getIpAddress(), true);
    }
}
