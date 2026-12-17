package gg.modl.minecraft.bungeechat;

import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatComponentsTest {

    @Test
    void aDottedWordGetsNoClickEvent() {
        BaseComponent[] components = ChatComponents.of(
                ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true."));

        assertEquals("Set command_sources.command_blocks in config.yml to true.", BaseComponent.toPlainText(components));
        for (BaseComponent component : components) assertNull(component.getClickEvent());
    }

    @Test
    void aPanelAddressStaysClickable() {
        BaseComponent[] components = ChatComponents.of(ChatText.fromLegacy("&bhttps://panel.example.com/appeal"));

        ClickEvent click = components[0].getClickEvent();
        assertEquals(ClickEvent.Action.OPEN_URL, click.getAction());
        assertEquals("https://panel.example.com/appeal", click.getValue());
        assertEquals(ChatColor.AQUA, components[0].getColor());
    }

    @Test
    void colorsAndDecorationsBecomeComponentStyles() {
        BaseComponent[] components = ChatComponents.of(ChatText.fromLegacy("&c&lBanned"));

        assertEquals(ChatColor.RED, components[0].getColor());
        assertTrue(components[0].isBold());
    }

    @Test
    void aHexColorFallsBackToTheNearestNamedColorOnTheOldestChatApi() {
        BaseComponent[] components = ChatComponents.of(ChatText.fromLegacy("\u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70Notice"));

        assertEquals(ChatColor.GOLD, components[0].getColor());
    }

    @Test
    void anEmptyTextIsOneEmptyComponent() {
        BaseComponent[] components = ChatComponents.of(ChatText.fromLegacy(""));

        assertEquals(1, components.length);
        assertEquals("", BaseComponent.toPlainText(components));
    }
}
