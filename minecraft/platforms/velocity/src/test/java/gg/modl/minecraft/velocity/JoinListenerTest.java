package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.session.ServerSwitchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JoinListenerTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private final PlayerSessionService sessions = mock(PlayerSessionService.class);
    private final Player player = mock(Player.class);
    private final JoinListener listener = new JoinListener(sessions, mock(ServerSwitchService.class));

    @BeforeEach
    void aPlayerIsConnected() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getUsername()).thenReturn("Steve");
    }

    @Test
    void theJoinWaitsUntilItIsRecorded() {
        CompletableFuture<Void> recorded = new CompletableFuture<>();
        when(sessions.handlePlayerJoin(PLAYER, "Steve", PlayerConnection.of(player))).thenReturn(recorded);

        EventTaskRun run = EventTaskRun.of(listener.onPostLogin(new PostLoginEvent(player)));
        assertFalse(run.isResumed());
        recorded.complete(null);

        assertTrue(run.isResumed());
    }

    @Test
    void aDisconnectEndsTheSessionOfThatConnection() {
        listener.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        verify(sessions).handlePlayerDisconnect(PLAYER, "Steve", PlayerConnection.of(player));
    }
}
