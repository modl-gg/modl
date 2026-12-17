package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SpigotChatTest {

    @Test
    void aDottedWordGetsNoClickEvent() {
        BaseComponent[] components = SpigotChat.components(
                ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true."));

        assertEquals("Set command_sources.command_blocks in config.yml to true.", BaseComponent.toPlainText(components));
        for (BaseComponent component : components) assertNull(component.getClickEvent());
    }

    @Test
    void aPanelAddressStaysClickable() {
        BaseComponent[] components = SpigotChat.components(ChatText.fromLegacy("&bhttps://panel.example.com/appeal"));

        ClickEvent click = components[0].getClickEvent();
        assertEquals(ClickEvent.Action.OPEN_URL, click.getAction());
        assertEquals("https://panel.example.com/appeal", click.getValue());
        assertEquals(ChatColor.AQUA, components[0].getColor());
    }

    @Test
    void colorsAndDecorationsBecomeComponentStyles() {
        BaseComponent[] components = SpigotChat.components(ChatText.fromLegacy("&c&lBanned"));

        assertEquals(ChatColor.RED, components[0].getColor());
        assertTrue(components[0].isBold());
    }

    @Test
    void aHexColorFallsBackToTheNearestNamedColorOnAnApiWithoutRgbColors() {
        BaseComponent[] components = SpigotChat.components(ChatText.fromLegacy("\u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70Notice"));

        assertEquals(ChatColor.GOLD, components[0].getColor());
    }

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
}
