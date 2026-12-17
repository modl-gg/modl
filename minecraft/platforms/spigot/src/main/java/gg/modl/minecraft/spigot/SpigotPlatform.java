package gg.modl.minecraft.spigot;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.spigot.wrapper.SpigotPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.command.error.CommandErrorCatalog;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.bukkit.BukkitLamp;
import revxrsal.commands.bukkit.BukkitLampConfig;
import revxrsal.commands.bukkit.actor.BukkitCommandActor;
import gg.modl.minecraft.spigot.command.CommandBlockExecutors;
import gg.modl.minecraft.spigot.command.SpigotCommandActor;
import gg.modl.minecraft.spigot.command.SignCommands;
import gg.modl.minecraft.spigot.command.SpigotCommandOrigins;
import gg.modl.minecraft.spigot.features.folia.FoliaScheduler;
import lombok.Setter;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.chat.ComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.function.Consumer;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import gg.modl.minecraft.core.util.PluginLogger;

public class SpigotPlatform implements Platform {
    private static final int NAME_DERIVED_UUID_VERSION = 3;
    private final Logger logger;
    private final File dataFolder;
    private final String configServerName;
    private final JavaPlugin plugin;
    private final ProxyForwarding proxyForwarding;
    private final PluginLogger pluginLogger;
    private final FoliaScheduler foliaScheduler;
    private @Setter @Nullable StaffAudience staffAudience;

    private final SkinTextureSource skinTextures;
    private final SpigotCommandNames commandNames;
    private final SignCommands signCommands;
    private @Nullable CommandBlockExecutors commandBlockExecutors;

    public SpigotPlatform(JavaPlugin plugin, Logger logger, File dataFolder, String configServerName,
                          ProxyForwarding proxyForwarding, SignCommands signCommands) {
        this.plugin = plugin;
        this.signCommands = signCommands;
        this.logger = logger;
        this.dataFolder = dataFolder;
        this.configServerName = configServerName;
        this.proxyForwarding = proxyForwarding;
        this.pluginLogger = PluginLogger.fromJul(logger);
        this.foliaScheduler = new FoliaScheduler(plugin);
        this.skinTextures = NativeSkinTextures.detect(Player.class, pluginLogger);
        this.commandNames = SpigotCommandNames.detect(plugin.getServer(), pluginLogger);
    }

    @Override
    public void broadcast(String string) {
        ChatText text = ChatText.fromLegacy(string);
        List<BaseComponent[]> message = SpigotChat.lines(text);
        String consoleLine = text.legacyText();
        runOnMainThread(() -> {
            Bukkit.getOnlinePlayers().forEach(player -> SpigotChat.send(player, message));
            Bukkit.getConsoleSender().sendMessage(consoleLine);
        });
    }

    @Override
    public void clearChat(int lines) {
        String blank = PlatformMessaging.blankLines(lines);
        runOnMainThread(() -> Bukkit.getOnlinePlayers().forEach(player -> player.sendMessage(blank)));
    }

    @Override
    public void staffBroadcast(String string) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffBroadcast(string, audience);
    }

    @Override
    public void staffBroadcast(String string, StaffAudience audience) {
        List<BaseComponent[]> message = SpigotChat.lines(ChatText.fromLegacy(string));
        runOnMainThread(() -> Bukkit.getOnlinePlayers().stream()
            .filter(player -> audience.includes(player.getUniqueId()))
            .forEach(player -> SpigotChat.send(player, message)));
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffJsonBroadcast(jsonMessage, audience);
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage, StaffAudience audience) {
        BaseComponent[] components = parseJson(jsonMessage);
        if (components == null) return;
        runOnMainThread(() -> Bukkit.getOnlinePlayers().stream()
            .filter(player -> audience.includes(player.getUniqueId()))
            .forEach(player -> player.spigot().sendMessage(components)));
    }

    @Override
    public void sendMessage(UUID uuid, String message) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) SpigotChat.send(player, message);
    }

    @Override
    public void sendJsonMessage(UUID uuid, String jsonMessage) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return;
        BaseComponent[] components = parseJson(jsonMessage);
        if (components != null) player.spigot().sendMessage(components);
    }

    private BaseComponent @Nullable [] parseJson(String jsonMessage) {
        try {
            return ComponentSerializer.parse(jsonMessage);
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Dropped a chat message whose component JSON could not be parsed", e);
            return null;
        }
    }

    @Override
    public boolean isOnline(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        return player != null && player.isOnline();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Lamp<BukkitCommandActor> buildLamp(Consumer<Lamp.Builder<? extends CommandActor>> configurator) {
        Lamp.Builder<BukkitCommandActor> builder = BukkitLamp.builder(createLampConfig());
        configurator.accept((Lamp.Builder) builder);
        return builder.build();
    }

    @Override
    public void describeCommandErrors(CommandErrorCatalog catalog) {
        SpigotCommandErrors.addTo(catalog);
    }

    @Override
    @SuppressWarnings("unchecked")
    public CommandActor networkConsoleActor(Lamp<? extends CommandActor> lamp, NetworkConsoleRun run) {
        return new SpigotConsoleActor((Lamp<BukkitCommandActor>) lamp, run);
    }

    @Override
    public @Nullable String commandBlockLimitation() {
        if (!commandBlockExecutors().targetsUnreadable()) return null;
        return "Command blocks cannot run modl commands on this Paper build: the target of /execute as cannot be read.";
    }

    private BukkitLampConfig<BukkitCommandActor> createLampConfig() {
        return BukkitLampConfig.<BukkitCommandActor>builder(plugin)
                .actorFactory(new SpigotCommandActor.Factory(new SpigotCommandOrigins(commandBlockExecutors(), signCommands)))
                .disableBrigadier()
                .build();
    }

    private synchronized CommandBlockExecutors commandBlockExecutors() {
        CommandBlockExecutors detected = commandBlockExecutors;
        if (detected == null) {
            detected = CommandBlockExecutors.detect(plugin.getServer(), pluginLogger);
            commandBlockExecutors = detected;
        }
        return detected;
    }

    @Override
    public @Nullable AbstractPlayer getAbstractPlayer(UUID uuid, boolean queryMojang) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) return toAbstractPlayer(player);

        if (!queryMojang) return null;
        return offlineProfile(uuid, Bukkit.getOfflinePlayer(uuid));
    }

    @Override
    @SuppressWarnings("deprecation")
    public @Nullable AbstractPlayer getAbstractPlayer(String username, boolean queryMojang) {
        Player player = Bukkit.getPlayerExact(username);
        if (player != null) return toAbstractPlayer(player);

        if (!queryMojang) return null;
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(username);
        if (!offlinePlayer.hasPlayedBefore()) return null;
        return offlineProfile(offlinePlayer.getUniqueId(), offlinePlayer);
    }

    private static @Nullable AbstractPlayer offlineProfile(UUID uuid, OfflinePlayer offlinePlayer) {
        String name = offlinePlayer.getName();
        return name == null ? null : new AbstractPlayer(uuid, name, false);
    }

    @Override
    public @Nullable CirrusPlayerWrapper getPlayerWrapper(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        return player != null ? new SpigotPlayerWrapper(player) : null;
    }

    @Override
    public Collection<AbstractPlayer> getOnlinePlayers() {
        return Bukkit.getOnlinePlayers().stream()
            .map(this::toAbstractPlayer)
            .collect(Collectors.toList());
    }

    @Override
    public @Nullable AbstractPlayer getPlayer(UUID uuid) {
        return getAbstractPlayer(uuid, false);
    }

    @Override
    public int getMaxPlayers() {
        return Bukkit.getMaxPlayers();
    }

    @Override
    public String getServerVersion() {
        return Bukkit.getVersion();
    }

    @Override
    public String getPlatformType() {
        return "spigot";
    }

    @Override
    public void runOnMainThread(Runnable task) {
        if (FoliaScheduler.isFolia()) {
            foliaScheduler.runGlobal(task);
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    @Override
    public void kickPlayer(AbstractPlayer player, String reason) {
        if (player == null) return;
        String message = Colors.get(reason);
        if (!FoliaScheduler.isFolia()) {
            runTaskWhileEnabled(() -> {
                Player bukkitPlayer = Bukkit.getPlayer(player.getUuid());
                if (bukkitPlayer != null) bukkitPlayer.kickPlayer(message);
            });
            return;
        }
        Player bukkitPlayer = Bukkit.getPlayer(player.getUuid());
        if (bukkitPlayer != null) kickNextTick(bukkitPlayer, message);
    }

    @Override
    public void kick(PlayerConnection connection, String reason) {
        Player bukkitPlayer = connection.as(Player.class);
        if (bukkitPlayer != null) kickNextTick(bukkitPlayer, Colors.get(reason));
    }

    private void kickNextTick(Player bukkitPlayer, String message) {
        if (!plugin.isEnabled()) return;
        Runnable kick = () -> {
            if (bukkitPlayer.isOnline()) bukkitPlayer.kickPlayer(message);
        };
        if (FoliaScheduler.isFolia()) foliaScheduler.runForEntityLater(bukkitPlayer, kick, 1);
        else runTaskWhileEnabled(kick);
    }

    private void runTaskWhileEnabled(Runnable task) {
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, task);
    }

    @Override
    public Collection<ConnectedPlayer> getConnectedPlayers() {
        List<ConnectedPlayer> connected = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            connected.add(new ConnectedPlayer(player.getUniqueId(), player.getName(), addressOf(player),
                    PlayerConnection.of(player)));
        }
        return connected;
    }

    @Override
    public String getServerName() {
        return configServerName;
    }

    @Override
    public File getDataFolder() {
        return dataFolder;
    }

    @Override
    public boolean isPluginEnabled(String name) {
        return Bukkit.getPluginManager().isPluginEnabled(name);
    }

    @Override
    public PluginLogger getLogger() {
        return pluginLogger;
    }

    @Override
    public boolean hostsServerFeatures() {
        return true;
    }

    @Override
    public boolean assignsOfflineUuids() {
        return !Bukkit.getOnlineMode() && proxyForwarding == ProxyForwarding.NONE;
    }

    @Override
    public boolean isOnlineModeAuthenticated(UUID uuid) {
        if (uuid.version() == NAME_DERIVED_UUID_VERSION) return false;
        return Bukkit.getOnlineMode() || proxyForwarding.forwardsIdentitiesVerifiedByASharedSecret();
    }

    private AbstractPlayer toAbstractPlayer(Player player) {
        return new AbstractPlayer(player.getUniqueId(), player.getName(), addressOf(player), player.isOnline());
    }

    private static @Nullable String addressOf(Player player) {
        return player.getAddress() != null ? player.getAddress().getAddress().getHostAddress() : null;
    }

    @Override
    public Collection<String> commandNames(String label) {
        return commandNames.of(label);
    }

    @Override
    public void dispatchPlayerCommand(UUID uuid, String command) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return;
        if (FoliaScheduler.isFolia()) {
            foliaScheduler.runForEntity(player, () -> player.performCommand(command));
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> player.performCommand(command));
        }
    }

    @Override
    public @Nullable String getPlayerSkinTexture(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return null;
        try {
            return skinTextures.texturesOf(player);
        } catch (ReflectiveOperationException | ClassCastException e) {
            logger.log(Level.FINE, "Failed to read native skin texture for " + uuid, e);
            return null;
        }
    }

    @Override
    public void log(String msg) {
        logger.info(msg);
    }
}
