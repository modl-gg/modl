package gg.modl.minecraft.bungee;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BungeeChatTest {
    private final BungeeChat chat = BungeeChat.detect(PluginLogger.fromJul(Logger.getLogger(BungeeChatTest.class.getName())));

    @Test
    void ampersandAndSectionCodesBothBecomeColours() {
        for (String text : new String[]{"&cBanned", "§cBanned"}) {
            BaseComponent part = onlyPart(chat.component(ChatText.fromLegacy(text)));
            assertEquals("Banned", part.toPlainText(), text);
            assertEquals(ChatColor.RED, part.getColor(), text);
        }
    }

    @Test
    void ampersandPairsThatAreNotColourCodesStayLiteral() {
        assertEquals("Tom & Jerry &z &x&#ff0000", chat.component(ChatText.fromLegacy("Tom & Jerry &z &x&#ff0000")).toPlainText());
    }

    @Test
    void theHexColourThatMiniMessageTagsRenderToIsKept() {
        BaseComponent part = onlyPart(chat.component(ChatText.fromLegacy("§x§f§f§8§8§0§0Notice")));

        assertEquals("Notice", part.toPlainText());
        assertEquals(ChatColor.of("#ff8800"), part.getColor());
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        TextComponent message = chat.component(ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true."));

        assertEquals("Set command_sources.command_blocks in config.yml to true.", message.toPlainText());
        for (BaseComponent part : message.getExtra()) assertNull(part.getClickEvent());
    }

    @Test
    void aPanelAddressStaysClickable() {
        BaseComponent part = onlyPart(chat.component(ChatText.fromLegacy("&bhttps://panel.example.com/appeal")));

        assertEquals(ClickEvent.Action.OPEN_URL, part.getClickEvent().getAction());
        assertEquals("https://panel.example.com/appeal", part.getClickEvent().getValue());
    }

    @Test
    void clicksAndHoverTextReachTheProxyComponents() {
        BaseComponent part = onlyPart(chat.component(ChatText.fromMarkup(
                "<click:suggest_command:'/note Steve '><hover:show_text:'<gray>Add a note'>[Note]</hover></click>")));

        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, part.getClickEvent().getAction());
        assertEquals("/note Steve ", part.getClickEvent().getValue());
        assertEquals(HoverEvent.Action.SHOW_TEXT, part.getHoverEvent().getAction());
        Text shown = (Text) part.getHoverEvent().getContents().get(0);
        assertEquals("Add a note", BaseComponent.toPlainText((BaseComponent[]) shown.getValue()));
    }

    @Test
    void aCurrentProxyCopiesToTheClipboard() {
        BaseComponent part = onlyPart(chat.component(ChatText.literal("CODE").onClick(TextClick.copyToClipboard("CODE"))));

        assertEquals(ClickEvent.Action.COPY_TO_CLIPBOARD, part.getClickEvent().getAction());
    }

    private static BaseComponent onlyPart(TextComponent component) {
        List<BaseComponent> parts = component.getExtra();
        assertTrue(parts != null && parts.size() == 1, String.valueOf(parts));
        return parts.get(0);
    }
}
