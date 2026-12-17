package gg.modl.minecraft.bungeechat;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatComponentsTest {
    private final ChatComponents components =
            ChatComponents.detect(PluginLogger.fromJul(Logger.getLogger(ChatComponentsTest.class.getName())));

    @Test
    void aDottedWordGetsNoClickEvent() {
        BaseComponent[] rendered = components.of(
                ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true."));

        assertEquals("Set command_sources.command_blocks in config.yml to true.", BaseComponent.toPlainText(rendered));
        for (BaseComponent component : rendered) assertNull(component.getClickEvent());
    }

    @Test
    void aPanelAddressStaysClickable() {
        BaseComponent[] rendered = components.of(ChatText.fromLegacy("&bhttps://panel.example.com/appeal"));

        ClickEvent click = rendered[0].getClickEvent();
        assertEquals(ClickEvent.Action.OPEN_URL, click.getAction());
        assertEquals("https://panel.example.com/appeal", click.getValue());
        assertEquals(ChatColor.AQUA, rendered[0].getColor());
    }

    @Test
    void clicksAndHoverTextReachTheComponent() {
        BaseComponent[] rendered = components.of(ChatText.fromMarkup(
                "<click:run_command:'/target Steve'><hover:show_text:'<red>Target'>[Report]</hover></click>"));

        assertEquals(ClickEvent.Action.RUN_COMMAND, rendered[0].getClickEvent().getAction());
        assertEquals("/target Steve", rendered[0].getClickEvent().getValue());
        HoverEvent hover = rendered[0].getHoverEvent();
        assertEquals(HoverEvent.Action.SHOW_TEXT, hover.getAction());
        assertEquals("Target", BaseComponent.toPlainText(hover.getValue()));
        assertEquals(ChatColor.RED, hover.getValue()[0].getColor());
    }

    @Test
    void aCopyClickSuggestsTheTextOnTheOldestChatApi() {
        BaseComponent[] rendered = components.of(ChatText.literal("ABC").onClick(TextClick.copyToClipboard("ABC")));

        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, rendered[0].getClickEvent().getAction());
        assertEquals("ABC", rendered[0].getClickEvent().getValue());
    }

    @Test
    void colorsAndDecorationsBecomeComponentStyles() {
        BaseComponent[] rendered = components.of(ChatText.fromLegacy("&c&lBanned"));

        assertEquals(ChatColor.RED, rendered[0].getColor());
        assertTrue(rendered[0].isBold());
    }

    @Test
    void aHexColorFallsBackToTheNearestNamedColorOnTheOldestChatApi() {
        BaseComponent[] rendered = components.of(ChatText.fromLegacy("\u00a7x\u00a7f\u00a7f\u00a78\u00a78\u00a70\u00a70Notice"));

        assertEquals(ChatColor.GOLD, rendered[0].getColor());
    }

    @Test
    void anEmptyTextIsOneEmptyComponent() {
        BaseComponent[] rendered = components.of(ChatText.fromLegacy(""));

        assertEquals(1, rendered.length);
        assertEquals("", BaseComponent.toPlainText(rendered));
    }

    @Test
    void everyNamedColorHasTheChatColorWithItsCode() {
        for (NamedColor color : NamedColor.values()) {
            assertEquals(color.legacy(), ChatComponents.namedChatColor(color).toString(), color.name());
        }
    }
}
