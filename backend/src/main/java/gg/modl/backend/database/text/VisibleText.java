package gg.modl.backend.database.text;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class VisibleText {
    private static final String IGNORABLE = "\\u00AD\\u034F\\u061C\\u115F\\u1160\\u17B4\\u17B5"
        + "\\u180B-\\u180F\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F"
        + "\\u3164\\uFE00-\\uFE0F\\uFEFF\\uFFA0\\uFFF0-\\uFFF8"
        + "\\x{1BCA0}-\\x{1BCA3}\\x{1D173}-\\x{1D17A}\\x{E0000}-\\x{E0FFF}";
    private static final Pattern HIDDEN = Pattern.compile("[" + IGNORABLE + "]");
    private static final Pattern VISIBLE = Pattern.compile("[^\\p{IsWhite_Space}\\p{Cc}\\u2800" + IGNORABLE + "]");

    private VisibleText() {
    }

    public static boolean isIn(@Nullable String text) {
        return text != null && VISIBLE.matcher(text).find();
    }

    public static boolean hidesCharacters(String text) {
        return HIDDEN.matcher(text).find();
    }
}
