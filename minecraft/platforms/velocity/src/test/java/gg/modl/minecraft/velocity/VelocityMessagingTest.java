package gg.modl.minecraft.velocity;

import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.PluginLogger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.Style;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VelocityMessagingTest {
    private final ProxyServer server = mock(ProxyServer.class);
    private final Player player = mock(Player.class);
    private final ConsoleCommandSource console = mock(ConsoleCommandSource.class);
    private final UUID playerId = UUID.randomUUID();
    private final VelocityPlatform platform = new VelocityPlatform(new Object(), server, mock(Logger.class), new File("build"),
            "proxy", mock(PluginLogger.class), false, new VelocityConsoleInput(() -> false, () -> new StackTraceElement[0], () -> new StackTraceElement[0]));

    VelocityMessagingTest() {
        when(player.getUniqueId()).thenReturn(playerId);
        when(server.getPlayer(playerId)).thenReturn(Optional.of(player));
        when(server.getAllPlayers()).thenReturn(List.of(player));
        when(server.getConsoleCommandSource()).thenReturn(console);
    }

    @Test
    void aClickableMessageReachesThePlayerWithItsClickAndHover() {
        platform.sendMessage(playerId, ChatText.literal("[Open]").onClick(TextClick.runCommand("/tickets"))
                .withHover(ChatText.literal("Open tickets")));

        verify(player).sendMessage(Component.text("[Open]", Style.style()
                .clickEvent(ClickEvent.runCommand("/tickets"))
                .hoverEvent(HoverEvent.showText(Component.text("Open tickets")))
                .build()));
    }

    @Test
    void anActionBarReachesThePlayerAsAnAdventureActionBar() {
        platform.sendActionBar(playerId, ChatText.literal("Muted in voice chat"));

        verify(player).sendActionBar(Component.text("Muted in voice chat"));
        verify(player, never()).sendMessage(any(Component.class));
    }

    @Test
    void aPlayerTaskRunsOnTheCallingThreadOnlyWhileThePlayerIsConnected() {
        UUID gone = UUID.randomUUID();
        when(server.getPlayer(gone)).thenReturn(Optional.empty());
        List<String> ran = new ArrayList<>();

        platform.runForPlayer(playerId, () -> ran.add(Thread.currentThread().getName()));
        platform.runForPlayer(gone, () -> ran.add("gone"));

        assertEquals(List.of(Thread.currentThread().getName()), ran);
    }

    @Test
    void aBroadcastReachesThePlayersAndTheConsole() {
        platform.broadcast(ChatText.literal("Chat was cleared"));

        verify(player).sendMessage(Component.text("Chat was cleared"));
        verify(console).sendMessage(Component.text("Chat was cleared"));
    }

    @Test
    void clearingTheChatLeavesTheConsoleAlone() {
        platform.clearChat(3);

        verify(player).sendMessage(any(Component.class));
        verifyNoInteractions(console);
    }

    @Test
    void theOnlinePlayersCarryTheirAddresses() {
        when(player.getUsername()).thenReturn("Steve");
        when(player.getRemoteAddress()).thenReturn(new InetSocketAddress(InetAddress.getLoopbackAddress(), 25565));

        assertEquals(List.of(new AbstractPlayer(playerId, "Steve", "127.0.0.1", true)),
                List.copyOf(platform.getOnlinePlayers()));
    }

    @Test
    void aStaffBroadcastReachesOnlyItsAudience() {
        platform.staffBroadcast(ChatText.literal("alert"), uuid -> false);

        verify(player, never()).sendMessage(any(Component.class));
    }
}
