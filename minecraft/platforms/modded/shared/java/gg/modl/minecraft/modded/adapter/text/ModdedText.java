package gg.modl.minecraft.modded.adapter.text;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.modded.adapter.compat.ComponentEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

public final class ModdedText {
    private ModdedText() {
    }

    public static Component plain(String text) {
        return Component.literal(text);
    }

    public static Component colored(String text) {
        return colored(ChatText.fromLegacy(text));
    }

    public static Component colored(ChatText text) {
        return component(text, true);
    }

    private static Component component(ChatText text, boolean interactive) {
        MutableComponent result = Component.empty();
        for (TextRun run : text.runs()) result.append(Component.literal(run.text()).withStyle(style(run, interactive)));
        return result;
    }

    private static Style style(TextRun run, boolean interactive) {
        RunColor color = run.style().color();
        Style style = color == null ? Style.EMPTY : styleOf(color);
        for (Decoration decoration : run.style().decorations()) style = decorated(style, decoration);
        if (!interactive) return style;
        TextClick click = run.click();
        ClickEvent clickEvent = click == null ? null : clickEvent(click);
        if (clickEvent != null) style = style.withClickEvent(clickEvent);
        ChatText hover = run.hover();
        if (hover != null && !hover.isEmpty()) style = style.withHoverEvent(ComponentEvents.showText(component(hover, false)));
        return style;
    }

    private static @Nullable ClickEvent clickEvent(TextClick click) {
        String value = click.value();
        try {
            return switch (click.action()) {
                case OPEN_URL -> ComponentEvents.openUrl(value);
                case RUN_COMMAND -> ComponentEvents.runCommand(value);
                case SUGGEST_COMMAND -> ComponentEvents.suggestCommand(value);
                case COPY_TO_CLIPBOARD -> ComponentEvents.copyToClipboard(value);
            };
        } catch (IllegalArgumentException unusable) {
            return null;
        }
    }

    private static Style styleOf(RunColor color) {
        NamedColor named = color.named();
        @Nullable ChatFormatting format = named == null ? null : ChatFormatting.getByCode(named.code());
        return format != null ? Style.EMPTY.applyLegacyFormat(format) : Style.EMPTY.withColor(TextColor.fromRgb(color.rgb()));
    }

    private static Style decorated(Style style, Decoration decoration) {
        return switch (decoration) {
            case OBFUSCATED -> style.withObfuscated(true);
            case BOLD -> style.withBold(true);
            case STRIKETHROUGH -> style.withStrikethrough(true);
            case UNDERLINED -> style.withUnderlined(true);
            case ITALIC -> style.withItalic(true);
        };
    }
}
