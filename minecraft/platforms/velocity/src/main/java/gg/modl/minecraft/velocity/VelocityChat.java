package gg.modl.minecraft.velocity;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextRun;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.List;

public final class VelocityChat {
    private VelocityChat() {}

    public static Component component(String legacyText) {
        return component(ChatText.fromLegacy(legacyText));
    }

    public static Component component(ChatText text) {
        List<TextRun> runs = text.runs();
        if (runs.isEmpty()) return Component.empty();
        if (runs.size() == 1) return runComponent(runs.get(0));
        return Component.text().append(runs.stream().map(VelocityChat::runComponent).toList()).build();
    }

    private static Component runComponent(TextRun run) {
        Style.Builder style = Style.style();
        RunColor color = run.style().color();
        if (color != null) style.color(textColor(color));
        for (Decoration decoration : run.style().decorations()) style.decoration(decoration(decoration), true);
        String link = run.link();
        if (link != null) style.clickEvent(ClickEvent.openUrl(link));
        return Component.text(run.text(), style.build());
    }

    private static TextColor textColor(RunColor color) {
        NamedColor named = color.named();
        if (named == null) return TextColor.color(color.rgb());
        NamedTextColor namedTextColor = NamedTextColor.namedColor(named.rgb());
        return namedTextColor != null ? namedTextColor : TextColor.color(named.rgb());
    }

    private static TextDecoration decoration(Decoration decoration) {
        return switch (decoration) {
            case OBFUSCATED -> TextDecoration.OBFUSCATED;
            case BOLD -> TextDecoration.BOLD;
            case STRIKETHROUGH -> TextDecoration.STRIKETHROUGH;
            case UNDERLINED -> TextDecoration.UNDERLINED;
            case ITALIC -> TextDecoration.ITALIC;
        };
    }
}
