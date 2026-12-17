package gg.modl.minecraft.velocity;

import gg.modl.minecraft.core.text.ChatText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VelocityChatTest {

    @Test
    void ampersandAndSectionCodesBothBecomeColours() {
        assertEquals(Component.text("Banned", NamedTextColor.RED), VelocityChat.component(ChatText.fromLegacy("&cBanned")));
        assertEquals(Component.text("Banned", NamedTextColor.RED), VelocityChat.component(ChatText.fromLegacy("§cBanned")));
    }

    @Test
    void ampersandPairsThatAreNotColourCodesStayLiteral() {
        for (String text : new String[]{"Tom & Jerry", "&z marks the spot", "&x&#ff0000", "Salt &pepper"}) {
            assertEquals(Component.text(text), VelocityChat.component(ChatText.fromLegacy(text)), text);
        }
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        assertEquals(Component.text("Set command_sources.command_blocks in config.yml to true.", NamedTextColor.GRAY),
                VelocityChat.component(ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true.")));
    }

    @Test
    void aPanelAddressStaysClickable() {
        assertEquals(Component.text("https://panel.example.com/appeal",
                        Style.style(NamedTextColor.AQUA, ClickEvent.openUrl("https://panel.example.com/appeal"))),
                VelocityChat.component(ChatText.fromLegacy("&bhttps://panel.example.com/appeal")));
    }

    @Test
    void clicksAndHoverTextBecomeComponentEvents() {
        assertEquals(Component.text("[Copy]", Style.style()
                        .clickEvent(ClickEvent.copyToClipboard("CODE"))
                        .hoverEvent(HoverEvent.showText(Component.text("Copy the code", NamedTextColor.GRAY)))
                        .build()),
                VelocityChat.component(ChatText.fromMarkup(
                        "<click:copy_to_clipboard:CODE><hover:show_text:'<gray>Copy the code'>[Copy]</hover></click>")));
    }

    @Test
    void theHexColourThatMiniMessageTagsRenderToIsKept() {
        assertEquals(Component.text("Notice", TextColor.color(0xFF8800)),
                VelocityChat.component(ChatText.fromLegacy("§x§f§f§8§8§0§0Notice")));
    }
}
