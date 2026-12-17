package gg.modl.minecraft.adventurechat;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventureComponentsTest {

    @Test
    void everyClickActionAndTheHoverTextAreKept() {
        Component rendered = AdventureComponents.of(ChatText.fromMarkup(
                "<click:run_command:/a>a</click><click:suggest_command:/b>b</click>"
                        + "<click:open_url:https://example.com>c</click><click:copy_to_clipboard:d>d</click>"
                        + "<hover:show_text:'<red>why'>e</hover>"));

        assertEquals(Component.text().append(
                Component.text("a", Style.style().clickEvent(ClickEvent.runCommand("/a")).build()),
                Component.text("b", Style.style().clickEvent(ClickEvent.suggestCommand("/b")).build()),
                Component.text("c", Style.style().clickEvent(ClickEvent.openUrl("https://example.com")).build()),
                Component.text("d", Style.style().clickEvent(ClickEvent.copyToClipboard("d")).build()),
                Component.text("e", Style.style().hoverEvent(HoverEvent.showText(Component.text("why", NamedTextColor.RED))).build())
        ).build(), rendered);
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        assertEquals(Component.text("Set command_sources.command_blocks in config.yml to true.", NamedTextColor.GRAY),
                AdventureComponents.of(ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true.")));
    }

    @Test
    void stylesBecomeAdventureStyles() {
        assertEquals(Component.text("Notice", Style.style(TextColor.color(0xFF8800), TextDecoration.BOLD)),
                AdventureComponents.of(ChatText.fromMarkup("<#FF8800><bold>Notice")));
    }

    @Test
    void hoverTextIsNeverInteractive() {
        assertEquals(Component.text("x", Style.style().hoverEvent(HoverEvent.showText(Component.text("https://example.com"))).build()),
                AdventureComponents.of(ChatText.literal("x").withHover(ChatText.fromLegacy("https://example.com"))));
    }

    @Test
    void everyNamedColorHasTheAdventureColorWithItsValue() {
        for (NamedColor color : NamedColor.values()) {
            assertEquals(color.rgb(), AdventureComponents.namedTextColor(color).value(), color.name());
        }
    }
}
