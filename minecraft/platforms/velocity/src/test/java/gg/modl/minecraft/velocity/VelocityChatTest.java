package gg.modl.minecraft.velocity;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VelocityChatTest {

    @Test
    void ampersandAndSectionCodesBothBecomeColours() {
        assertEquals(Component.text("Banned", NamedTextColor.RED), VelocityChat.component("&cBanned"));
        assertEquals(Component.text("Banned", NamedTextColor.RED), VelocityChat.component("§cBanned"));
    }

    @Test
    void ampersandPairsThatAreNotColourCodesStayLiteral() {
        for (String text : new String[]{"Tom & Jerry", "&z marks the spot", "&x&#ff0000", "Salt &pepper"}) {
            assertEquals(Component.text(text), VelocityChat.component(text), text);
        }
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        assertEquals(Component.text("Set command_sources.command_blocks in config.yml to true.", NamedTextColor.GRAY),
                VelocityChat.component("&7Set command_sources.command_blocks in config.yml to true."));
    }

    @Test
    void aPanelAddressStaysClickable() {
        assertEquals(Component.text("https://panel.example.com/appeal",
                        Style.style(NamedTextColor.AQUA, ClickEvent.openUrl("https://panel.example.com/appeal"))),
                VelocityChat.component("&bhttps://panel.example.com/appeal"));
    }

    @Test
    void theHexColourThatMiniMessageTagsRenderToIsKept() {
        assertEquals(Component.text("Notice", TextColor.color(0xFF8800)),
                VelocityChat.component("§x§f§f§8§8§0§0Notice"));
    }
}
