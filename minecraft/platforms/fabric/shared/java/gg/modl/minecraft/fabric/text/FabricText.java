package gg.modl.minecraft.fabric.text;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.RunColor;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.fabric.compat.ComponentEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

public final class FabricText {
    private FabricText() {
    }

    public static Component plain(String text) {
        return Component.literal(text);
    }

    public static Component colored(String text) {
        return colored(ChatText.fromLegacy(text));
    }

    public static Component colored(ChatText text) {
        MutableComponent result = Component.empty();
        for (TextRun run : text.runs()) result.append(Component.literal(run.text()).withStyle(style(run)));
        return result;
    }

    private static Style style(TextRun run) {
        RunColor color = run.style().color();
        Style style = color == null ? Style.EMPTY : styleOf(color);
        for (Decoration decoration : run.style().decorations()) style = decorated(style, decoration);
        String link = run.link();
        if (link != null) style = style.withClickEvent(ComponentEvents.openUrl(link));
        return style;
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
