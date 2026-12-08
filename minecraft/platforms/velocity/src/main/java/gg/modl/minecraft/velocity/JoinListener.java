package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.session.SessionRecorder;
import gg.modl.minecraft.core.session.ServerSwitchService;
import lombok.RequiredArgsConstructor;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
public class JoinListener {
    private final PlayerSessionService sessions;
    private final ServerSwitchService serverSwitchService;

    @Subscribe
    public EventTask onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        CompletableFuture<Void> joined = sessions.handlePlayerJoin(player.getUniqueId(), player.getUsername(),
                PlayerConnection.of(player));
        return EventTask.resumeWhenComplete(joined.copy().completeOnTimeout(null, SessionRecorder.PROXY_JOIN_WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        sessions.handlePlayerDisconnect(player.getUniqueId(), player.getUsername(), PlayerConnection.of(player));
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        serverSwitchService.handleServerSwitch(
                event.getPlayer().getUniqueId(), event.getPlayer().getUsername(),
                event.getServer().getServerInfo().getName());
    }
}
