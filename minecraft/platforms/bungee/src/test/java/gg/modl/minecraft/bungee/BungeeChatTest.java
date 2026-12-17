package gg.modl.minecraft.bungee;

import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BungeeChatTest {

    @Test
    void ampersandAndSectionCodesBothBecomeColours() {
        for (String text : new String[]{"&cBanned", "§cBanned"}) {
            BaseComponent part = onlyPart(BungeeChat.component(text));
            assertEquals("Banned", part.toPlainText(), text);
            assertEquals(ChatColor.RED, part.getColor(), text);
        }
    }

    @Test
    void ampersandPairsThatAreNotColourCodesStayLiteral() {
        assertEquals("Tom & Jerry &z &x&#ff0000", BungeeChat.component("Tom & Jerry &z &x&#ff0000").toPlainText());
    }

    @Test
    void theHexColourThatMiniMessageTagsRenderToIsKept() {
        BaseComponent part = onlyPart(BungeeChat.component("§x§f§f§8§8§0§0Notice"));

        assertEquals("Notice", part.toPlainText());
        assertEquals(ChatColor.of("#ff8800"), part.getColor());
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        TextComponent message = BungeeChat.component("&7Set command_sources.command_blocks in config.yml to true.");

        assertEquals("Set command_sources.command_blocks in config.yml to true.", message.toPlainText());
        for (BaseComponent part : message.getExtra()) assertNull(part.getClickEvent());
    }

    @Test
    void aPanelAddressStaysClickable() {
        BaseComponent part = onlyPart(BungeeChat.component("&bhttps://panel.example.com/appeal"));

        assertEquals(ClickEvent.Action.OPEN_URL, part.getClickEvent().getAction());
        assertEquals("https://panel.example.com/appeal", part.getClickEvent().getValue());
    }

    private static BaseComponent onlyPart(TextComponent component) {
        List<BaseComponent> parts = component.getExtra();
        assertTrue(parts != null && parts.size() == 1, String.valueOf(parts));
        return parts.get(0);
    }
}
