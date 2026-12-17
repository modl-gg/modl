package gg.modl.minecraft.adventurechat;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.List;

public final class AdventureComponents {
    private AdventureComponents() {
    }

    public static Component of(ChatText text) {
        return of(text, true);
    }

    private static Component of(ChatText text, boolean interactive) {
        List<TextRun> runs = text.runs();
        if (runs.isEmpty()) return Component.empty();
        if (runs.size() == 1) return component(runs.get(0), interactive);
        TextComponent.Builder joined = Component.text();
        for (TextRun run : runs) joined.append(component(run, interactive));
        return joined.build();
    }

    private static Component component(TextRun run, boolean interactive) {
        Style.Builder style = Style.style();
        RunColor color = run.style().color();
        if (color != null) style.color(textColor(color));
        for (Decoration decoration : run.style().decorations()) style.decoration(decoration(decoration), true);
        if (interactive) {
            TextClick click = run.click();
            if (click != null) style.clickEvent(clickEvent(click));
            ChatText hover = run.hover();
            if (hover != null && !hover.isEmpty()) style.hoverEvent(HoverEvent.showText(of(hover, false)));
        }
        return Component.text(run.text(), style.build());
    }

    private static ClickEvent clickEvent(TextClick click) {
        switch (click.action()) {
            case OPEN_URL:
                return ClickEvent.openUrl(click.value());
            case RUN_COMMAND:
                return ClickEvent.runCommand(click.value());
            case SUGGEST_COMMAND:
                return ClickEvent.suggestCommand(click.value());
            case COPY_TO_CLIPBOARD:
                return ClickEvent.copyToClipboard(click.value());
        }
        throw new IllegalArgumentException("Unknown click action " + click.action());
    }

    private static TextColor textColor(RunColor color) {
        NamedColor named = color.named();
        return named == null ? TextColor.color(color.rgb()) : namedTextColor(named);
    }

    static NamedTextColor namedTextColor(NamedColor color) {
        return NamedTextColor.nearestTo(TextColor.color(color.rgb()));
    }

    private static TextDecoration decoration(Decoration decoration) {
        switch (decoration) {
            case OBFUSCATED:
                return TextDecoration.OBFUSCATED;
            case BOLD:
                return TextDecoration.BOLD;
            case STRIKETHROUGH:
                return TextDecoration.STRIKETHROUGH;
            case UNDERLINED:
                return TextDecoration.UNDERLINED;
            case ITALIC:
                return TextDecoration.ITALIC;
        }
        throw new IllegalArgumentException("Unknown decoration " + decoration);
    }
}
