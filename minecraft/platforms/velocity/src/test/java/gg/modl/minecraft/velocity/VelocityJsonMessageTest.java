package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import gg.modl.minecraft.core.util.PluginLogger;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VelocityJsonMessageTest {
    private static final String UNPARSEABLE_JSON = "{\"text\":";

    private final ProxyServer server = mock(ProxyServer.class);
    private final Logger logger = mock(Logger.class);
    private final Player player = mock(Player.class);
    private final UUID playerId = UUID.randomUUID();
    private final VelocityPlatform platform = new VelocityPlatform(new Object(), server, logger, new File("build"),
            "proxy", mock(PluginLogger.class), false, new VelocityConsoleInput(() -> false, () -> new StackTraceElement[0]));

    VelocityJsonMessageTest() {
        when(player.getUniqueId()).thenReturn(playerId);
        when(server.getPlayer(playerId)).thenReturn(Optional.of(player));
        when(server.getAllPlayers()).thenReturn(List.of(player));
    }

    @Test
    void aParseableMessageReachesThePlayer() {
        platform.sendJsonMessage(playerId, "{\"text\":\"hello\"}");

        verify(player).sendMessage(Component.text("hello"));
    }

    @Test
    void anUnparseableMessageIsDroppedAndLogged() {
        platform.sendJsonMessage(playerId, UNPARSEABLE_JSON);

        verify(player, never()).sendMessage(any(Component.class));
        verify(logger).warn(anyString(), any(Throwable.class));
    }

    @Test
    void anUnparseableBroadcastIsDroppedAndLogged() {
        platform.staffJsonBroadcast(UNPARSEABLE_JSON, uuid -> true);

        verify(player, never()).sendMessage(any(Component.class));
        verify(logger).warn(anyString(), any(Throwable.class));
    }
}
