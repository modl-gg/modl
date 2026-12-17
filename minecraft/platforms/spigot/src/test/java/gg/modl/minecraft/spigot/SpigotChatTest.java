package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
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
    private final SpigotChat chat = TestChats.chat();

    @Test
    void everyLineIsItsOwnChatMessage() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        chat.send(player, ChatText.fromLegacy("first\nsecond"));

        assertEquals(Arrays.asList("first", "second"), received.plainLines());
    }

    @Test
    void anEmptyMessageIsOneBlankLine() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        chat.send(player, ChatText.fromLegacy(""));

        assertEquals(Collections.singletonList(""), received.plainLines());
    }

    @Test
    void aConsoleReceivesTheTranslatedLegacyText() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        chat.send(console, ChatText.fromLegacy("&cSee config.yml"));

        verify(console).sendMessage("\u00a7cSee config.yml");
    }

    @Test
    void aCommandRunAsAnotherPlayerAnswersItsCallerWithComponents() {
        Player caller = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(caller);
        ProxiedCommandSender proxied = mock(ProxiedCommandSender.class);
        when(proxied.getCaller()).thenReturn(caller);

        chat.send(proxied, ChatText.fromLegacy("&7Set command_sources.execute_as in config.yml."));

        assertEquals(Collections.singletonList("Set command_sources.execute_as in config.yml."), received.plainLines());
        for (BaseComponent component : received.messages().get(0)) assertNull(component.getClickEvent());
        verify(proxied, never()).sendMessage("\u00a77Set command_sources.execute_as in config.yml.");
    }

    @Test
    void aPlayerGetsClicksHoverTextAndNoLinkOnDottedWords() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        chat.send(player, ChatText.fromMarkup("<click:open_url:https://panel.example.com/ticket/1>"
                + "<hover:show_text:'Open ticket'>[Open]</hover></click> see config.yml"));

        BaseComponent[] line = received.messages().get(0);
        assertEquals("[Open] see config.yml", BaseComponent.toPlainText(line));
        assertEquals(ClickEvent.Action.OPEN_URL, line[0].getClickEvent().getAction());
        assertEquals("https://panel.example.com/ticket/1", line[0].getClickEvent().getValue());
        assertEquals("Open ticket", BaseComponent.toPlainText(line[0].getHoverEvent().getValue()));
        assertNull(line[1].getClickEvent());
    }

    @Test
    void theSpigot188ChatApiSuggestsCopiedTextAndShowsHexAsANamedColor() {
        Player player = mock(Player.class);
        ReceivedChat received = ReceivedChat.of(player);

        chat.send(player, ChatText.fromMarkup("<#FF8800><click:copy_to_clipboard:CODE>CODE</click>"));

        BaseComponent component = received.messages().get(0)[0];
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, component.getClickEvent().getAction());
        assertEquals(ChatColor.GOLD, component.getColor());
    }

    @Test
    void theConsoleGetsOnlyTheLegacyText() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        chat.send(console, ChatText.fromMarkup("<gray>Open <click:run_command:/help>help</click>"));

        verify(console).sendMessage("\u00a77Open help");
    }

    @Test
    void anErrorIsRedForTheConsole() {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        chat.send(console, ChatText.error("Unknown player"));

        verify(console).sendMessage("\u00a7cUnknown player");
    }
}
