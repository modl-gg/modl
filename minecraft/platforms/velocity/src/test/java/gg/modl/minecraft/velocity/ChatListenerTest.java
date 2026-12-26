package gg.modl.minecraft.velocity;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.chat.ChatSender;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("deprecation")
class ChatListenerTest {
    private static final UUID PLAYER = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

    private final ChatService chat = mock(ChatService.class);
    private final CommandInterceptService commands = mock(CommandInterceptService.class);
    private final ChatCommandLogService log = mock(ChatCommandLogService.class);
    private final Player player = mock(Player.class);
    private final ChatListener listener = new ChatListener(chat, commands, log, id -> PLAYER.equals(id) ? player : null);

    @BeforeEach
    void aPlayerIsConnected() {
        when(player.getUniqueId()).thenReturn(PLAYER);
        when(player.getUsername()).thenReturn("Steve");
        when(player.getCurrentServer()).thenReturn(Optional.empty());
    }

    @Test
    void aRefusedMessageIsDeniedAndAnswered() {
        when(chat.handleChat(any(), eq("hello"), eq(false), any())).thenAnswer(invocation -> {
            invocation.<Consumer<ChatText>>getArgument(3).accept(ChatText.literal("You are muted"));
            return ChatService.Result.CANCELLED;
        });
        PlayerChatEvent event = new PlayerChatEvent(player, "hello");

        listener.onPlayerChat(event);

        assertFalse(event.getResult().isAllowed());
        verify(player).sendMessage(Component.text("You are muted"));
    }

    @Test
    void anAllowedMessageKeepsTheRewriteOfAnotherPlugin() {
        when(chat.handleChat(any(), anyString(), anyBoolean(), any())).thenReturn(ChatService.Result.ALLOWED);
        PlayerChatEvent event = new PlayerChatEvent(player, "hello");
        PlayerChatEvent.ChatResult rewritten = PlayerChatEvent.ChatResult.message("hi");
        event.setResult(rewritten);

        listener.onPlayerChat(event);

        assertEquals(rewritten, event.getResult());
    }

    @Test
    void theDeliveredMessageIsRecordedAsOtherPluginsLeftIt() {
        ChatSender steve = ChatSender.connected(id -> player, player, PLAYER, "Steve").orElseThrow();
        PlayerChatEvent rewritten = new PlayerChatEvent(player, "hello");
        rewritten.setResult(PlayerChatEvent.ChatResult.message("hi"));
        PlayerChatEvent denied = new PlayerChatEvent(player, "spam");
        denied.setResult(PlayerChatEvent.ChatResult.denied());

        listener.onPlayerChatDelivered(rewritten);
        listener.onPlayerChatDelivered(denied);

        verify(chat).recordChat(steve, "hi", "unknown", false);
        verify(chat).recordChat(steve, "spam", "unknown", true);
    }

    @Test
    void chatOfSomeoneWhoIsNotTheConnectedPlayerIsIgnored() {
        Player imitation = mock(Player.class);
        when(imitation.getUniqueId()).thenReturn(PLAYER);
        when(imitation.getUsername()).thenReturn("Steve");
        PlayerChatEvent event = new PlayerChatEvent(imitation, "hello");

        listener.onPlayerChat(event);
        listener.onPlayerChatDelivered(event);

        assertTrue(event.getResult().isAllowed());
        verifyNoInteractions(chat);
    }

    @ParameterizedTest
    @EnumSource(value = CommandInterceptService.CommandResult.class, names = {"BLOCKED_FROZEN", "BLOCKED_MUTED"})
    void aBlockedCommandIsDeniedAndAnswered(CommandInterceptService.CommandResult blocked) {
        when(commands.check(PLAYER, "msg Alex hi")).thenReturn(blocked);
        when(commands.getNotice(blocked, PLAYER)).thenReturn(ChatText.literal("You cannot do that now"));
        CommandExecuteEvent event = new CommandExecuteEvent(player, "msg Alex hi");

        listener.onCommandExecute(event);

        assertFalse(event.getResult().isAllowed());
        verify(player).sendMessage(Component.text("You cannot do that now"));
    }

    @Test
    void anAllowedCommandPassesAndIsLogged() {
        when(commands.check(PLAYER, "spawn")).thenReturn(CommandInterceptService.CommandResult.ALLOWED);
        CommandExecuteEvent event = new CommandExecuteEvent(player, "spawn");

        listener.onCommandExecute(event);
        listener.onCommandRan(event);

        assertTrue(event.getResult().isAllowed());
        verify(player, never()).sendMessage(any(Component.class));
        verify(log).addCommand(PLAYER.toString(), "Steve", "/spawn", "unknown");
    }

    @Test
    void consoleCommandsAreNeitherCheckedNorLogged() {
        CommandExecuteEvent event = new CommandExecuteEvent(mock(ConsoleCommandSource.class), "stop");

        listener.onCommandExecute(event);
        listener.onCommandRan(event);

        verifyNoInteractions(commands, log);
    }

    @Test
    void decisionsComeFirstAndTheRecordComesJustBeforeTheSignedChatVerdict() throws NoSuchMethodException {
        assertEquals(PostOrder.FIRST, subscription("onPlayerChat", PlayerChatEvent.class).order());
        assertEquals(PostOrder.FIRST, subscription("onCommandExecute", CommandExecuteEvent.class).order());
        Subscribe delivered = subscription("onPlayerChatDelivered", PlayerChatEvent.class);
        assertEquals(PostOrder.CUSTOM, delivered.order());
        assertEquals(Short.MIN_VALUE + 1, delivered.priority());
    }

    private static Subscribe subscription(String handler, Class<?> event) throws NoSuchMethodException {
        return ChatListener.class.getMethod(handler, event).getAnnotation(Subscribe.class);
    }
}
