package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.text.UnsafeCharacters;
import org.jspecify.annotations.Nullable;

public final class PlayerText {
    private static final char FULLWIDTH_AMPERSAND = '＆';
    private static final char FULLWIDTH_REVERSE_SOLIDUS = '＼';

    private PlayerText() {
    }

    public static String plain(@Nullable String value) {
        if (value == null) return "";
        return UnsafeCharacters.removed(value)
                .replace('&', FULLWIDTH_AMPERSAND)
                .replace('\\', FULLWIDTH_REVERSE_SOLIDUS);
    }
}
