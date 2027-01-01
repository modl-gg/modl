package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.ChatCommandLogService;
import gg.modl.minecraft.core.chat.ChatSender;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.command.AsyncCommandExecutor;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.core.login.LoginVerdict;
import gg.modl.minecraft.core.login.VerdictDeadline;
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
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.PluginManager;
import net.md_5.bungee.event.EventBus;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    void aCheckThatNeverAnswersRefusesTheLogin() throws InterruptedException {
        LoginEntrance entrance = mock(LoginEntrance.class);
        when(entrance.admit(any())).thenReturn(new CompletableFuture<>());
        when(entrance.refusalTextAfterFailure()).thenReturn(ChatText.fromLegacy("Your bans could not be checked"));
        eventBus.register(new BungeeLoginListener(mock(Plugin.class), entrance, PluginLogger.fromJul(Logger.getLogger("test")),
                new BungeeSkinResolver(PluginLogger.fromJul(Logger.getLogger("test"))), CHAT, new VerdictDeadline(50)));
        PendingConnection connection = mock(PendingConnection.class);
        when(connection.getUniqueId()).thenReturn(PLAYER);
        when(connection.getName()).thenReturn("Steve");
        when(connection.getSocketAddress()).thenReturn(new InetSocketAddress(InetAddress.getLoopbackAddress(), 25565));
        CountDownLatch decided = new CountDownLatch(1);
        LoginEvent login = new LoginEvent(connection, (result, error) -> decided.countDown());

        eventBus.post(login);
        login.postCall();

        assertTrue(decided.await(10, TimeUnit.SECONDS));
        assertTrue(login.isCancelled());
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
    void anAcceptedCommandIsDispatchedAndLoggedOnce() {
        CommandRun run = new CommandRun();
        ChatEvent command = new ChatEvent(player, mock(Connection.class), "/ban Griefer");

        eventBus.post(command);

        assertTrue(command.isCancelled());
        verify(run.commands).dispatchCommand(player, "ban Griefer");
        verify(run.log).addCommand(PLAYER.toString(), "Steve", "/ban Griefer", "unknown");
    }

    @Test
    void aCommandAnotherPluginCancelsIsNotDispatched() {
        CommandRun run = new CommandRun();
        CancelsAtNormal loginPlugin = new CancelsAtNormal();
        eventBus.register(loginPlugin);
        eventBus.post(new ChatEvent(player, mock(Connection.class), "/ban Griefer"));
        eventBus.unregister(loginPlugin);
        eventBus.register(new CancelsAtHighest());
        eventBus.post(new ChatEvent(player, mock(Connection.class), "/ban Griefer"));

        verify(run.commands, never()).dispatchCommand(any(), any());
        verify(run.log, times(2)).addCommand(PLAYER.toString(), "Steve", "/ban Griefer", "unknown");
    }

    @Test
    void aCommandAnotherPluginRewritesIsDispatchedAsRewritten() {
        CommandRun run = new CommandRun();
        eventBus.register(new RewritesTheCommand());

        eventBus.post(new ChatEvent(player, mock(Connection.class), "/b Griefer"));

        verify(run.commands).dispatchCommand(player, "ban Griefer");
    }

    @Test
    void aCommandModlRefusesIsCancelledBeforeOtherPluginsSeeIt() {
        CommandRun run = new CommandRun();
        when(run.intercept.check(PLAYER, "/ban Griefer")).thenReturn(CommandInterceptService.CommandResult.BLOCKED_FROZEN);
        when(run.intercept.getNotice(CommandInterceptService.CommandResult.BLOCKED_FROZEN, PLAYER)).thenReturn(ChatText.literal("You are frozen."));
        SeesTheCommand later = new SeesTheCommand();
        eventBus.register(later);

        eventBus.post(new ChatEvent(player, mock(Connection.class), "/ban Griefer"));

        assertTrue(later.cancelledBefore);
        verify(run.commands, never()).dispatchCommand(any(), any());
    }

    private final class CommandRun {
        private final CommandInterceptService intercept = mock(CommandInterceptService.class);
        private final ChatCommandLogService log = mock(ChatCommandLogService.class);
        private final PluginManager commands = mock(PluginManager.class);

        private CommandRun() {
            AsyncCommandExecutor executor = mock(AsyncCommandExecutor.class);
            ProxyServer proxy = mock(ProxyServer.class);
            when(proxy.getPluginManager()).thenReturn(commands);
            when(intercept.check(eq(PLAYER), any())).thenReturn(CommandInterceptService.CommandResult.ALLOWED);
            when(executor.isAsyncCommand("ban")).thenReturn(true);
            doAnswer(invocation -> {
                invocation.<Runnable>getArgument(0).run();
                return null;
            }).when(executor).execute(any(), any());
            eventBus.register(new BungeeChatListener(mock(ChatService.class), intercept, log, executor,
                    mock(LocaleManager.class), proxy, CHAT, id -> player));
        }
    }

    public static final class CancelsAtNormal implements Listener {
        @EventHandler
        public void onChat(ChatEvent event) {
            event.setCancelled(true);
        }
    }

    public static final class CancelsAtHighest implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onChat(ChatEvent event) {
            event.setCancelled(true);
        }
    }

    public static final class RewritesTheCommand implements Listener {
        @EventHandler
        public void onChat(ChatEvent event) {
            event.setMessage("/ban Griefer");
        }
    }

    public static final class SeesTheCommand implements Listener {
        private boolean cancelledBefore;

        @EventHandler(priority = EventPriority.LOW)
        public void onChat(ChatEvent event) {
            cancelledBefore = event.isCancelled();
        }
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
