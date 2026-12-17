package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

public enum NamedColor {
    BLACK('0', 0x000000),
    DARK_BLUE('1', 0x0000AA),
    DARK_GREEN('2', 0x00AA00),
    DARK_AQUA('3', 0x00AAAA),
    DARK_RED('4', 0xAA0000),
    DARK_PURPLE('5', 0xAA00AA),
    GOLD('6', 0xFFAA00),
    GRAY('7', 0xAAAAAA),
    DARK_GRAY('8', 0x555555),
    BLUE('9', 0x5555FF),
    GREEN('a', 0x55FF55),
    AQUA('b', 0x55FFFF),
    RED('c', 0xFF5555),
    LIGHT_PURPLE('d', 0xFF55FF),
    YELLOW('e', 0xFFFF55),
    WHITE('f', 0xFFFFFF);

    private static final String LEGACY_PREFIX = "\u00a7";
    private static final int CHANNEL_MASK = 0xFF;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    private final char code;
    private final int rgb;

    NamedColor(char code, int rgb) {
        this.code = code;
        this.rgb = rgb;
    }

    public char code() {
        return code;
    }

    public int rgb() {
        return rgb;
    }

    public String legacy() {
        return LEGACY_PREFIX + code;
    }

    static @Nullable NamedColor byCode(char code) {
        for (NamedColor color : values()) {
            if (color.code == code) return color;
        }
        return null;
    }

    static NamedColor nearest(int rgb) {
        NamedColor nearest = WHITE;
        int nearestDistance = Integer.MAX_VALUE;
        for (NamedColor color : values()) {
            int distance = distance(color.rgb, rgb);
            if (distance < nearestDistance) {
                nearest = color;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private static int distance(int first, int second) {
        int red = channel(first, RED_SHIFT) - channel(second, RED_SHIFT);
        int green = channel(first, GREEN_SHIFT) - channel(second, GREEN_SHIFT);
        int blue = channel(first, 0) - channel(second, 0);
        return red * red + green * green + blue * blue;
    }

    private static int channel(int rgb, int shift) {
        return (rgb >> shift) & CHANNEL_MASK;
    }
}
