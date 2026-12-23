package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BungeePlatformMessagingTest {
    private static final Logger LOGGER = Logger.getLogger(BungeePlatformMessagingTest.class.getName());

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final ProxiedPlayer player = mock(ProxiedPlayer.class);
    private final UUID playerId = UUID.randomUUID();
    private final BungeePlatform platform = new BungeePlatform(mock(Plugin.class), LOGGER, new File("build"), "proxy", false,
            mock(BungeeSkinResolver.class), BungeeChat.detect(PluginLogger.fromJul(LOGGER)));

    BungeePlatformMessagingTest() {
        when(proxy.getPlayer(playerId)).thenReturn(player);
        when(player.isConnected()).thenReturn(true);
    }

    @Test
    void anActionBarIsSentAtTheActionBarPosition() {
        try (MockedStatic<ProxyServer> instance = mockStatic(ProxyServer.class)) {
            instance.when(ProxyServer::getInstance).thenReturn(proxy);

            platform.sendActionBar(playerId, ChatText.literal("Muted in voice chat"));

            ArgumentCaptor<BaseComponent> sent = ArgumentCaptor.forClass(BaseComponent.class);
            verify(player).sendMessage(eq(ChatMessageType.ACTION_BAR), sent.capture());
            assertEquals("Muted in voice chat", sent.getValue().toPlainText());
            verify(player, never()).sendMessage(any(BaseComponent.class));
        }
    }

    @Test
    void aPlayerTaskRunsOnTheCallingThreadOnlyWhileThePlayerIsConnected() {
        UUID gone = UUID.randomUUID();
        List<String> ran = new ArrayList<>();
        try (MockedStatic<ProxyServer> instance = mockStatic(ProxyServer.class)) {
            instance.when(ProxyServer::getInstance).thenReturn(proxy);

            platform.runForPlayer(playerId, () -> ran.add(Thread.currentThread().getName()));
            platform.runForPlayer(gone, () -> ran.add("gone"));
        }

        assertEquals(Collections.singletonList(Thread.currentThread().getName()), ran);
    }
}
