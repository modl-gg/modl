package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import gg.modl.minecraft.core.text.ChatText;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SpigotChatListenerTest {

    @Test
    void commandsAnotherPluginAlreadyRefusedAreNotCheckedAgain() throws NoSuchMethodException {
        EventHandler handler = SpigotChatListener.class
                .getMethod("onCommandPreprocess", PlayerCommandPreprocessEvent.class).getAnnotation(EventHandler.class);

        assertTrue(handler.ignoreCancelled());
    }

    @Test
    void theChecksRunBeforeThePanelConnectsAndRecordNothing() {
        List<EventPriority> priorities = Arrays.stream(SpigotChatListener.class.getDeclaredMethods())
                .map(method -> method.getAnnotation(EventHandler.class))
                .filter(Objects::nonNull)
                .map(EventHandler::priority)
                .collect(Collectors.toList());

        assertEquals(Arrays.asList(EventPriority.LOWEST, EventPriority.LOWEST), priorities);
    }

    @Test
    void aMutedCommandIsRefusedAndAnswered() {
        UUID uuid = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        CommandInterceptService commands = mock(CommandInterceptService.class);
        ChatText notice = ChatText.literal("You are muted");
        when(commands.check(uuid, "/msg Alex hi")).thenReturn(CommandInterceptService.CommandResult.BLOCKED_MUTED);
        when(commands.getNotice(CommandInterceptService.CommandResult.BLOCKED_MUTED, uuid)).thenReturn(notice);
        SpigotChat chat = mock(SpigotChat.class);
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(player, "/msg Alex hi", Collections.<Player>emptySet());

        new SpigotChatListener(mock(ChatService.class), commands, chat, id -> player).onCommandPreprocess(event);

        assertTrue(event.isCancelled());
        verify(chat).send(player, notice);
    }

    @Test
    void aCommandThatRanIsRecordedAfterEveryOtherPlugin() throws NoSuchMethodException {
        UUID uuid = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Steve");
        ChatCommandLogService log = mock(ChatCommandLogService.class);

        new RanCommandListener(log, () -> "survival").onCommandRan(
                new PlayerCommandPreprocessEvent(player, "/spawn", Collections.<Player>emptySet()));

        verify(log).addCommand(uuid.toString(), "Steve", "/spawn", "survival");
        assertEquals(EventPriority.MONITOR, RanCommandListener.class
                .getMethod("onCommandRan", PlayerCommandPreprocessEvent.class).getAnnotation(EventHandler.class).priority());
    }

    @Test
    void aFakePlayersChatIsLeftAlone() {
        ChatService chatService = mock(ChatService.class);
        Player fake = mock(Player.class);
        when(fake.getUniqueId()).thenReturn(UUID.randomUUID());
        when(fake.getName()).thenReturn("Fake");
        SpigotChatListener listener = new SpigotChatListener(chatService, mock(CommandInterceptService.class),
                mock(SpigotChat.class), id -> null);
        AsyncPlayerChatEvent event = new AsyncPlayerChatEvent(true, fake, "hello", Collections.<Player>emptySet());

        listener.onPlayerChat(event);

        verifyNoInteractions(chatService);
        assertFalse(event.isCancelled());
    }
}
