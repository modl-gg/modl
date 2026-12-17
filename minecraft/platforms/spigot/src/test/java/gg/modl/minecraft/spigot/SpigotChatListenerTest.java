package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.service.ChatCommandLogService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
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
    void aFakePlayersChatIsLeftAlone() {
        ChatService chatService = mock(ChatService.class);
        Player fake = mock(Player.class);
        when(fake.getUniqueId()).thenReturn(UUID.randomUUID());
        when(fake.getName()).thenReturn("Fake");
        SpigotChatListener listener = new SpigotChatListener(chatService, mock(CommandInterceptService.class),
                mock(ChatCommandLogService.class), () -> "survival", mock(SpigotChat.class), id -> null);
        AsyncPlayerChatEvent event = new AsyncPlayerChatEvent(true, fake, "hello", Collections.<Player>emptySet());

        listener.onPlayerChat(event);

        verifyNoInteractions(chatService);
        assertFalse(event.isCancelled());
    }
}
