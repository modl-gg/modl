package gg.modl.minecraft.paper;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.StaffAudience;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.util.StringUtil;
import gg.modl.minecraft.spigot.SpigotPlatform;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.bukkit.BukkitLamp;
import revxrsal.commands.bukkit.BukkitLampConfig;
import revxrsal.commands.bukkit.actor.BukkitCommandActor;
import revxrsal.commands.command.CommandActor;

import java.io.File;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

@SuppressWarnings("unused") // Used by reflection
public class PaperPlatform extends SpigotPlatform {

    private static final JSONComponentSerializer JSON_COMPONENT_SERIALIZER = JSONComponentSerializer.json();

    public PaperPlatform(JavaPlugin plugin, Logger logger, File dataFolder, String configServerName,
                         ProxyForwarding proxyForwarding) {
        super(plugin, logger, dataFolder, configServerName, proxyForwarding);
    }

    private static @Nullable AbstractPlayer offlineProfile(UUID uuid, OfflinePlayer offlinePlayer) {
        String name = offlinePlayer.getName();
        return name == null ? null : new AbstractPlayer(uuid, name, false);
    }

    @Override
    public void broadcast(String string) {
        runOnMainThread(() -> Bukkit.broadcast(Colors.get(string)));
    }

    @Override
    public void staffBroadcast(String string) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffBroadcast(string, audience);
    }

    @Override
    public void staffBroadcast(String string, StaffAudience audience) {
        Component message = Colors.get(string);
        runOnMainThread(() -> Bukkit.getOnlinePlayers().stream()
                .filter(player -> audience.includes(player.getUniqueId()))
                .forEach(player -> player.sendMessage(message)));
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage) {
        StaffAudience audience = staffAudience;
        if (audience != null) staffJsonBroadcast(jsonMessage, audience);
    }

    @Override
    public void staffJsonBroadcast(String jsonMessage, StaffAudience audience) {
        runOnMainThread(() -> Bukkit.getOnlinePlayers().stream()
                .filter(player -> audience.includes(player.getUniqueId()))
                .forEach(player -> player.sendMessage(JSON_COMPONENT_SERIALIZER.deserialize(jsonMessage))));
    }

    @Override
    public void sendMessage(UUID uuid, String message) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) player.sendMessage(Colors.get(StringUtil.unescapeNewlines(message)));
    }

    @Override
    public void sendJsonMessage(UUID uuid, String jsonMessage) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) player.sendMessage(JSON_COMPONENT_SERIALIZER.deserialize(jsonMessage));
    }

    @Override
    public boolean isOnline(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        return player != null && player.isOnline();
    }

    @Override
    public Lamp<BukkitCommandActor> buildLamp(Consumer<Lamp.Builder<? extends CommandActor>> configurator) {
        Lamp.Builder<BukkitCommandActor> builder = BukkitLamp.builder(createLampConfig());
        builder.defaultMessageSender((sender, message) -> sender.sender().sendMessage(Colors.get(message)));
        builder.defaultErrorSender((sender, message) -> sender.sender().sendMessage(Colors.get(message).color(NamedTextColor.RED)));
        configurator.accept(builder);
        return builder.build();
    }

    private BukkitLampConfig<BukkitCommandActor> createLampConfig() {
        return BukkitLampConfig.builder(plugin).build();
    }

    @Override
    public @Nullable AbstractPlayer getAbstractPlayer(UUID uuid, boolean queryMojang) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) return toAbstractPlayer(player);

        if (!queryMojang) return null;
        return offlineProfile(uuid, Bukkit.getOfflinePlayer(uuid));
    }

    @Override
    public @Nullable AbstractPlayer getAbstractPlayer(String username, boolean queryMojang) {
        Player player = Bukkit.getPlayer(username);
        if (player != null) return toAbstractPlayer(player);

        if (!queryMojang) return null;
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(username);
        if (!offlinePlayer.hasPlayedBefore()) return null;
        return offlineProfile(offlinePlayer.getUniqueId(), offlinePlayer);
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
    public void runOnMainThread(Runnable task) {
        Bukkit.getGlobalRegionScheduler().run(plugin, _ -> task.run());
    }

    @Override
    public void kickPlayer(AbstractPlayer player, String reason) {
        if (player == null) return;
        Player bukkitPlayer = Bukkit.getPlayer(player.getUuid());
        if (bukkitPlayer != null && bukkitPlayer.isOnline())
            bukkitPlayer.kick(Colors.get(StringUtil.unescapeNewlines(reason)));
    }

    @Override
    public boolean isPluginEnabled(String name) {
        return Bukkit.getPluginManager().isPluginEnabled(name);
    }

    @Override
    public boolean assignsOfflineUuids() {
        return !Bukkit.getOnlineMode() && proxyForwarding == ProxyForwarding.NONE;
    }

    @Override
    public boolean isOnlineModeAuthenticated(UUID uuid) {
        if (uuid.version() == 3) return false;
        return Bukkit.getOnlineMode() || proxyForwarding.forwardsIdentitiesVerifiedByASharedSecret();
    }

    private AbstractPlayer toAbstractPlayer(Player player) {
        String ip = player.getAddress() != null ? player.getAddress().getAddress().getHostAddress() : null;
        return new AbstractPlayer(player.getUniqueId(), player.getName(), ip, player.isOnline());
    }

    @Override
    public void dispatchPlayerCommand(UUID uuid, String command) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return;
        player.getScheduler().run(plugin,
                _ -> player.performCommand(command), () -> {
                }
        );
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
}
