package gg.modl.minecraft.fabric;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.command.FabricCommandActor;
import gg.modl.minecraft.fabric.command.FabricCommands;
import gg.modl.minecraft.fabric.compat.Profiles;
import gg.modl.minecraft.fabric.menu.FabricMenus;
import gg.modl.minecraft.fabric.text.FabricText;
import gg.modl.minecraft.fabric.text.JsonText;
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
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class FabricPlatform implements Platform {
    private static final int NAME_DERIVED_UUID_VERSION = 3;

    private final FabricServer server;
    private final FabricCommands commands;
    private final FabricMenus menus;
    private final PluginLogger logger;
    private final File dataFolder;
    private final String serverName;
    private final String serverVersion;
    private final int configuredMaxPlayers;
    private final ProxyForwarding proxyForwarding;
    private volatile @Nullable StaffAudience staffAudience;

    public FabricPlatform(FabricServer server, FabricCommands commands, FabricMenus menus, PluginLogger logger,
                          File dataFolder, String serverName, String serverVersion, int configuredMaxPlayers,
                          ProxyForwarding proxyForwarding) {
        this.server = server;
        this.commands = commands;
        this.menus = menus;
        this.logger = logger;
        this.dataFolder = dataFolder;
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.configuredMaxPlayers = configuredMaxPlayers;
        this.proxyForwarding = proxyForwarding;
    }

    @Override
    public void broadcast(String string) {
        Component message = FabricText.colored(string);
        server.execute(() -> {
            MinecraftServer running = server.current();
            if (running == null) return;
            for (ServerPlayer player : players()) player.sendSystemMessage(message);
            running.sendSystemMessage(message);
        });
    }

    @Override
    public void clearChat(int lines) {
        Component blank = FabricText.plain(PlatformMessaging.blankLines(lines));
        server.execute(() -> players().forEach(player -> player.sendSystemMessage(blank)));
    }

    @Override
    public void staffBroadcast(String string) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffBroadcast(string, audience);
    }

    @Override
    public void staffBroadcast(String string, StaffAudience audience) {
        sendToAudience(FabricText.colored(string), audience);
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffJsonBroadcast(jsonMessage, audience);
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage, StaffAudience audience) {
        Component message = parseJson(jsonMessage);
        if (message != null) sendToAudience(message, audience);
    }

    private void sendToAudience(Component message, StaffAudience audience) {
        server.execute(() -> {
            for (ServerPlayer player : players()) {
                if (audience.includes(player.getUUID())) player.sendSystemMessage(message);
            }
        });
    }

    @Override
    public void sendMessage(UUID uuid, String message) {
        ServerPlayer player = onlinePlayer(uuid);
        if (player != null) player.sendSystemMessage(FabricText.colored(message));
    }

    @Override
    public void sendJsonMessage(UUID uuid, String jsonMessage) {
        ServerPlayer player = onlinePlayer(uuid);
        if (player == null) return;
        Component message = parseJson(jsonMessage);
        if (message != null) player.sendSystemMessage(message);
    }

    private @Nullable Component parseJson(String jsonMessage) {
        try {
            return JsonText.parse(jsonMessage);
        } catch (IllegalArgumentException malformed) {
            logger.warning("Dropped a chat message whose component JSON could not be parsed", malformed);
            return null;
        }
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
        ServerPlayer player = running.getPlayerList().getPlayerByName(username);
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
    public void kickPlayer(AbstractPlayer player, String reason) {
        Component message = FabricText.colored(reason);
        server.later(() -> {
            ServerPlayer online = onlinePlayer(player.getUuid());
            if (online != null) online.connection.disconnect(message);
        }, 1);
    }

    @Override
    public void kick(PlayerConnection connection, String reason) {
        ServerGamePacketListenerImpl listener = connection.as(ServerGamePacketListenerImpl.class);
        if (listener == null) return;
        Component message = FabricText.colored(reason);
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
    public boolean hasConsoleSender(CommandActor actor) {
        return actor instanceof FabricCommandActor fabricActor && fabricActor.isServerConsole();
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
            if (running != null) running.getCommands().performPrefixedCommand(FabricServer.consoleSource(running), command);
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
    public void log(String msg) {
        logger.info(msg);
    }

    @Override
    public String getServerVersion() {
        return serverVersion;
    }

    @Override
    public String getPlatformType() {
        return "fabric";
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
        return FabricMods.isLoaded(name);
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
