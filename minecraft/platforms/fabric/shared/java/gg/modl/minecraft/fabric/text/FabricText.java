package gg.modl.minecraft.fabric.text;

import dev.simplix.cirrus.text.LegacyColorCodes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

public final class FabricText {
    private static final char SECTION = '§';
    private static final char HEX_MARKER = 'x';
    private static final int HEX_DIGITS = 6;
    private static final int HEX_SEQUENCE_LENGTH = 2 + HEX_DIGITS * 2;
    private static final int HEX_RADIX = 16;

    private FabricText() {
    }

    public static Component plain(String text) {
        return Component.literal(text);
    }

    public static Component colored(String text) {
        String legacy = LegacyColorCodes.translateAmpersandCodes(text);
        MutableComponent result = Component.empty();
        StringBuilder segment = new StringBuilder();
        Style style = Style.EMPTY;
        int index = 0;
        while (index < legacy.length()) {
            char current = legacy.charAt(index);
            if (current == SECTION && index + 1 < legacy.length()) {
                @Nullable TextColor hex = hexColorAt(legacy, index);
                if (hex != null) {
                    appendSegment(result, segment, style);
                    style = Style.EMPTY.withColor(hex);
                    index += HEX_SEQUENCE_LENGTH;
                    continue;
                }
                @Nullable ChatFormatting format = ChatFormatting.getByCode(legacy.charAt(index + 1));
                if (format != null) {
                    appendSegment(result, segment, style);
                    style = format == ChatFormatting.RESET ? Style.EMPTY : style.applyLegacyFormat(format);
                    index += 2;
                    continue;
                }
            }
            segment.append(current);
            index++;
        }
        appendSegment(result, segment, style);
        return result;
    }

    private static void appendSegment(MutableComponent result, StringBuilder segment, Style style) {
        if (segment.length() == 0) return;
        result.append(Component.literal(segment.toString()).withStyle(style));
        segment.setLength(0);
    }

    private static @Nullable TextColor hexColorAt(String legacy, int index) {
        if (Character.toLowerCase(legacy.charAt(index + 1)) != HEX_MARKER || index + HEX_SEQUENCE_LENGTH > legacy.length()) return null;
        StringBuilder digits = new StringBuilder(HEX_DIGITS);
        for (int digit = 0; digit < HEX_DIGITS; digit++) {
            int position = index + 2 + digit * 2;
            char value = legacy.charAt(position + 1);
            if (legacy.charAt(position) != SECTION || Character.digit(value, HEX_RADIX) < 0) return null;
            digits.append(value);
        }
        return TextColor.fromRgb(Integer.parseInt(digits.toString(), HEX_RADIX));
    }
}
