package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

@RequiredArgsConstructor
public class SpigotListener implements Listener {
    private final PlayerSessionService sessions;
    private final PluginLogger logger;

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Futures.ignoreResult(sessions.handlePlayerJoin(player.getUniqueId(), player.getName(), PlayerConnection.of(player)),
                logger);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        sessions.handlePlayerDisconnect(player.getUniqueId(), player.getName(), PlayerConnection.of(player));
    }
}
