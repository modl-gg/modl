package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.session.SessionRecorder;
import gg.modl.minecraft.core.session.ServerSwitchService;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.RequiredArgsConstructor;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.AsyncEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
public class BungeeListener implements Listener {
    private static final boolean POST_LOGIN_WAITS = AsyncEvent.class.isAssignableFrom(PostLoginEvent.class);

    private final BungeePlatform platform;
    private final Plugin plugin;
    private final PlayerSessionService sessions;
    private final ServerSwitchService serverSwitchService;

    @EventHandler
    public void onPostLogin(PostLoginEvent event) {
        ProxiedPlayer player = event.getPlayer();
        CompletableFuture<Void> joined = sessions.handlePlayerJoin(player.getUniqueId(), player.getName(),
                PlayerConnection.of(player));
        PluginLogger logger = platform.getLogger();
        if (!POST_LOGIN_WAITS) {
            Futures.ignoreResult(joined, logger);
            return;
        }
        event.registerIntent(plugin);
        Futures.whenComplete(Java8Collections.orTimeout(joined, SessionRecorder.PROXY_JOIN_WAIT_SECONDS, TimeUnit.SECONDS),
                (settled, failure) -> event.completeIntent(plugin), logger);
    }

    @EventHandler
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        ProxiedPlayer player = event.getPlayer();
        sessions.handlePlayerDisconnect(player.getUniqueId(), player.getName(), PlayerConnection.of(player));
    }

    @EventHandler
    public void onServerSwitch(ServerSwitchEvent event) {
        serverSwitchService.handleServerSwitch(
                event.getPlayer().getUniqueId(), event.getPlayer().getName(),
                platform.getPlayerServer(event.getPlayer().getUniqueId()));
    }
}
