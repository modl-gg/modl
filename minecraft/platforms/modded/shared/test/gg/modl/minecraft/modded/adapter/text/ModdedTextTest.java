package gg.modl.minecraft.modded.adapter.text;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.modded.adapter.BootstrapsTheGame;
import gg.modl.minecraft.modded.adapter.compat.ComponentEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@BootstrapsTheGame
class ModdedTextTest {
    @BeforeAll
    static void bootstrapTheGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void everyClickActionIsKept() {
        List<Component> parts = ModdedText.colored(ChatText.fromMarkup(
                "<click:run_command:/a>a</click><click:suggest_command:/b>b</click>"
                        + "<click:open_url:https://example.com>c</click><click:copy_to_clipboard:d>d</click>")).getSiblings();

        assertEquals(ComponentEvents.runCommand("/a"), parts.get(0).getStyle().getClickEvent());
        assertEquals(ComponentEvents.suggestCommand("/b"), parts.get(1).getStyle().getClickEvent());
        assertEquals(ComponentEvents.openUrl("https://example.com"), parts.get(2).getStyle().getClickEvent());
        assertEquals(ComponentEvents.copyToClipboard("d"), parts.get(3).getStyle().getClickEvent());
    }

    @Test
    void hoverTextKeepsItsStyleButNoClicks() {
        Component part = ModdedText.colored(ChatText.fromMarkup("<hover:show_text:'<red>https://example.com'>x</hover>"))
                .getSiblings().get(0);

        Component shown = Component.empty().append(Component.literal("https://example.com")
                .withStyle(Style.EMPTY.applyLegacyFormat(ChatFormatting.RED)));
        assertEquals(ComponentEvents.showText(shown), part.getStyle().getHoverEvent());
    }

    @Test
    void aDottedWordGetsNoClickEvent() {
        Component message = ModdedText.colored(ChatText.fromLegacy("&7Set command_sources.command_blocks in config.yml to true."));

        assertEquals("Set command_sources.command_blocks in config.yml to true.", message.getString());
        for (Component part : message.getSiblings()) assertNull(part.getStyle().getClickEvent());
    }

    @Test
    void everyNamedColorIsRenderedWithItsValue() {
        for (NamedColor color : NamedColor.values()) {
            Component part = ModdedText.colored(ChatText.literal("x").colored(color)).getSiblings().get(0);
            assertEquals(color.rgb(), Objects.requireNonNull(part.getStyle().getColor()).getValue(), color.name());
        }
    }
}
