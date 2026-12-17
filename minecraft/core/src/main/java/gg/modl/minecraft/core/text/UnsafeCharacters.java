package gg.modl.minecraft.core.text;

import java.util.regex.Pattern;

public final class UnsafeCharacters {
    private static final Pattern SECTION_CODE = Pattern.compile("\\u00a7[0-9a-fk-orx]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTROL_OR_DIRECTION = Pattern.compile("[\\p{Cc}\\u2028\\u2029\\u202a-\\u202e\\u2066-\\u2069]");

    private UnsafeCharacters() {
    }

    public static String withoutSectionCodes(String text) {
        return text.indexOf(LegacyCodes.SECTION) < 0 ? text : SECTION_CODE.matcher(text).replaceAll("");
    }

    public static String removed(String text) {
        return CONTROL_OR_DIRECTION.matcher(withoutSectionCodes(text)).replaceAll("");
    }
}
