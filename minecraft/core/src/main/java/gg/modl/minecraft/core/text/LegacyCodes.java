package gg.modl.minecraft.core.text;

import dev.simplix.cirrus.text.LegacyColorCodes;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

final class LegacyCodes {
    private static final char SECTION = '\u00a7';
    private static final char HEX_MARKER = 'x';
    private static final char RESET = 'r';
    private static final int CODE_LENGTH = 2;
    private static final int HEX_DIGITS = 6;
    private static final int HEX_SEQUENCE_LENGTH = CODE_LENGTH + HEX_DIGITS * CODE_LENGTH;
    private static final int HEX_RADIX = 16;

    private final String text;
    private final List<TextRun> runs = new ArrayList<>();
    private final StringBuilder pending = new StringBuilder();
    private TextStyle style = TextStyle.PLAIN;

    private LegacyCodes(String text) {
        this.text = LegacyColorCodes.translateAmpersandCodes(text);
    }

    static List<TextRun> parse(String text) {
        return new LegacyCodes(text).parse();
    }

    static String write(List<TextRun> runs) {
        StringBuilder legacy = new StringBuilder();
        TextStyle written = TextStyle.PLAIN;
        for (TextRun run : runs) {
            TextStyle style = run.style();
            if (!style.equals(written)) writeChange(legacy, written, style);
            written = style;
            legacy.append(run.text());
        }
        return legacy.toString();
    }

    private static void writeChange(StringBuilder legacy, TextStyle from, TextStyle to) {
        boolean onlyAddsDecorations = Objects.equals(from.color(), to.color()) && to.decorations().containsAll(from.decorations());
        if (!onlyAddsDecorations) {
            writeStyle(legacy, to);
            return;
        }
        for (Decoration decoration : to.decorations()) {
            if (!from.has(decoration)) legacy.append(SECTION).append(decoration.code());
        }
    }

    private static void writeStyle(StringBuilder legacy, TextStyle style) {
        RunColor color = style.color();
        if (color == null) {
            legacy.append(SECTION).append(RESET);
        } else {
            writeColor(legacy, color);
        }
        for (Decoration decoration : style.decorations()) legacy.append(SECTION).append(decoration.code());
    }

    private static void writeColor(StringBuilder legacy, RunColor color) {
        NamedColor named = color.named();
        if (named != null) {
            legacy.append(SECTION).append(named.code());
            return;
        }
        legacy.append(SECTION).append(HEX_MARKER);
        for (char digit : color.hex().substring(1).toCharArray()) legacy.append(SECTION).append(digit);
    }

    private List<TextRun> parse() {
        int index = 0;
        while (index < text.length()) {
            int consumed = text.charAt(index) == SECTION ? applyCode(index) : 0;
            if (consumed > 0) {
                index += consumed;
            } else {
                pending.append(text.charAt(index));
                index++;
            }
        }
        flush();
        return runs;
    }

    private int applyCode(int index) {
        if (index + 1 >= text.length()) return 0;
        char code = Character.toLowerCase(text.charAt(index + 1));
        if (code == HEX_MARKER) {
            RunColor hex = hexColorAt(index);
            if (hex == null) return 0;
            restyle(TextStyle.colored(hex));
            return HEX_SEQUENCE_LENGTH;
        }
        if (code == RESET) {
            restyle(TextStyle.PLAIN);
            return CODE_LENGTH;
        }
        NamedColor named = NamedColor.byCode(code);
        if (named != null) {
            restyle(TextStyle.colored(RunColor.of(named)));
            return CODE_LENGTH;
        }
        Decoration decoration = Decoration.byCode(code);
        if (decoration == null) return 0;
        restyle(style.with(decoration));
        return CODE_LENGTH;
    }

    private void restyle(TextStyle next) {
        flush();
        style = next;
    }

    private void flush() {
        if (pending.length() == 0) return;
        runs.add(new TextRun(pending.toString(), style, null));
        pending.setLength(0);
    }

    private @Nullable RunColor hexColorAt(int index) {
        if (index + HEX_SEQUENCE_LENGTH > text.length()) return null;
        StringBuilder digits = new StringBuilder(HEX_DIGITS);
        for (int digit = 0; digit < HEX_DIGITS; digit++) {
            int position = index + CODE_LENGTH + digit * CODE_LENGTH;
            char value = text.charAt(position + 1);
            if (text.charAt(position) != SECTION || Character.digit(value, HEX_RADIX) < 0) return null;
            digits.append(value);
        }
        return RunColor.rgb(Integer.parseInt(digits.toString().toLowerCase(Locale.ROOT), HEX_RADIX));
    }
}
