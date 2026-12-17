package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.AsyncCommandExecutor;
import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.ChatSender;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.session.PlayerSessionService;
import gg.modl.minecraft.core.session.ServerSwitchService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.connection.Connection;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.event.LoginEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventBus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BungeeEventBusDispatchTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
    private static final BungeeChat CHAT = BungeeChat.detect(PluginLogger.fromJul(Logger.getLogger("test")));

    private final EventBus eventBus = new EventBus();
    private final ProxiedPlayer player = mock(ProxiedPlayer.class);

    BungeeEventBusDispatchTest() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getName()).thenReturn("Steve");
    }

    @Test
    void theProxyEventBusReachesTheLoginEntrance() {
        LoginEntrance entrance = mock(LoginEntrance.class);
        when(entrance.admit(any())).thenReturn(CompletableFuture.completedFuture(LoginVerdict.refused(ChatText.fromLegacy("modl is starting"))));
        eventBus.register(new BungeeLoginListener(mock(Plugin.class), entrance, PluginLogger.fromJul(Logger.getLogger("test")),
                new BungeeSkinResolver(PluginLogger.fromJul(Logger.getLogger("test"))), CHAT));
        PendingConnection connection = mock(PendingConnection.class);
        when(connection.getUniqueId()).thenReturn(PLAYER);
        when(connection.getName()).thenReturn("Steve");
        when(connection.getSocketAddress()).thenReturn(new InetSocketAddress(InetAddress.getLoopbackAddress(), 25565));
        LoginEvent login = new LoginEvent(connection, (result, error) -> { });

        eventBus.post(login);

        assertTrue(login.isCancelled());
        verify(entrance).admit(new LoginAttempt(PLAYER, "Steve", "127.0.0.1", null));
    }

    @Test
    void aLoginAnotherPluginRefusedNeverReachesTheEntrance() {
        LoginEntrance entrance = mock(LoginEntrance.class);
        eventBus.register(new BungeeLoginListener(mock(Plugin.class), entrance, PluginLogger.fromJul(Logger.getLogger("test")),
                new BungeeSkinResolver(PluginLogger.fromJul(Logger.getLogger("test"))), CHAT));
        PendingConnection connection = mock(PendingConnection.class);
        when(connection.getUniqueId()).thenReturn(PLAYER);
        LoginEvent login = new LoginEvent(connection, (result, error) -> { });
        login.setCancelled(true);

        eventBus.post(login);

        verify(entrance, never()).admit(any());
        verify(entrance).skip(PLAYER);
    }

    @Test
    void theProxyEventBusReachesTheChatListener() {
        ChatService chatService = mock(ChatService.class);
        eventBus.register(new BungeeChatListener(chatService, mock(CommandInterceptService.class),
                mock(ChatCommandLogService.class), mock(AsyncCommandExecutor.class), mock(LocaleManager.class),
                mock(ProxyServer.class), CHAT, id -> player));

        eventBus.post(new ChatEvent(player, mock(Connection.class), "hello"));

        verify(chatService).handleChat(eq(ChatSender.connected(id -> player, player, PLAYER, "Steve").get()), eq("hello"),
                eq(false), any());
    }

    @Test
    void aFakePlayersChatIsLeftAlone() {
        ChatService chatService = mock(ChatService.class);
        eventBus.register(new BungeeChatListener(chatService, mock(CommandInterceptService.class),
                mock(ChatCommandLogService.class), mock(AsyncCommandExecutor.class), mock(LocaleManager.class),
                mock(ProxyServer.class), CHAT, id -> null));

        eventBus.post(new ChatEvent(player, mock(Connection.class), "hello"));

        verifyNoInteractions(chatService);
    }

    @Test
    void aCommandTheBusyExecutorRefusesIsAnsweredInsteadOfDropped() {
        CommandInterceptService intercept = mock(CommandInterceptService.class);
        when(intercept.check(PLAYER, "/ban Griefer")).thenReturn(CommandInterceptService.CommandResult.ALLOWED);
        AsyncCommandExecutor busyExecutor = mock(AsyncCommandExecutor.class);
        when(busyExecutor.isAsyncCommand("ban")).thenReturn(true);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(busyExecutor).execute(any(), any());
        LocaleManager locale = mock(LocaleManager.class);
        when(locale.text("menus.common.action_failed")).thenReturn(ChatText.literal("That did not work; try again in a moment."));
        ProxyServer proxy = mock(ProxyServer.class);
        eventBus.register(new BungeeChatListener(mock(ChatService.class), intercept, mock(ChatCommandLogService.class),
                busyExecutor, locale, proxy, CHAT, id -> player));
        ChatEvent command = new ChatEvent(player, mock(Connection.class), "/ban Griefer");

        eventBus.post(command);

        assertTrue(command.isCancelled());
        ArgumentCaptor<BaseComponent> reply = ArgumentCaptor.forClass(BaseComponent.class);
        verify(player).sendMessage(reply.capture());
        assertEquals("That did not work; try again in a moment.", reply.getValue().toPlainText());
        verify(proxy, never()).getPluginManager();
    }

    @Test
    void theProxyEventBusReachesThePlayerListener() {
        PlayerSessionService sessions = mock(PlayerSessionService.class);
        eventBus.register(new BungeeListener(null, mock(Plugin.class), sessions,
                mock(ServerSwitchService.class)));

        eventBus.post(new PlayerDisconnectEvent(player));

        verify(sessions).handlePlayerDisconnect(PLAYER, "Steve", PlayerConnection.of(player));
    }
}
