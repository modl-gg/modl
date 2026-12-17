package gg.modl.minecraft.core.text;

import org.jspecify.annotations.Nullable;

public enum Decoration {
    OBFUSCATED('k'),
    BOLD('l'),
    STRIKETHROUGH('m'),
    UNDERLINED('n'),
    ITALIC('o');

    private final char code;

    Decoration(char code) {
        this.code = code;
    }

    char code() {
        return code;
    }

    static @Nullable Decoration byCode(char code) {
        for (Decoration decoration : values()) {
            if (decoration.code == code) return decoration;
        }
        return null;
    }
}
