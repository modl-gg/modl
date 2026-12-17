package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpigotChatTest {

    @Test
    void everyLineIsItsOwnChatMessage() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        SpigotChat.send(player, "first\nsecond");

        assertEquals(Arrays.asList("first", "second"), received.plainLines());
    }

    @Test
    void anEmptyMessageIsOneBlankLine() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        SpigotChat.send(player, "");

        assertEquals(Collections.singletonList(""), received.plainLines());
    }

    @Test
    void aConsoleReceivesTheTranslatedLegacyText() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        SpigotChat.send(console, "&cSee config.yml");

        verify(console).sendMessage("\u00a7cSee config.yml");
    }

    @Test
    void aCommandRunAsAnotherPlayerAnswersItsCallerWithComponents() {
        Player caller = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(caller);
        ProxiedCommandSender proxied = mock(ProxiedCommandSender.class);
        when(proxied.getCaller()).thenReturn(caller);

        SpigotChat.send(proxied, "&7Set command_sources.execute_as in config.yml.");

        assertEquals(Collections.singletonList("Set command_sources.execute_as in config.yml."), received.plainLines());
        for (BaseComponent component : received.messages().get(0)) assertNull(component.getClickEvent());
        verify(proxied, never()).sendMessage("\u00a77Set command_sources.execute_as in config.yml.");
    }

    @Test
    void anErrorIsRedForTheConsole() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        SpigotChat.send(console, ChatText.error("Unknown player"));

        verify(console).sendMessage("\u00a7cUnknown player");
    }
}
