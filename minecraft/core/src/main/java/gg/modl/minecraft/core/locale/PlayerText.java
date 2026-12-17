package gg.modl.minecraft.core.locale;

import gg.modl.minecraft.core.text.Placeholders;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class PlayerText {
    private static final char FULLWIDTH_AMPERSAND = '＆';
    private static final char FULLWIDTH_REVERSE_SOLIDUS = '＼';
    private static final Pattern UNSAFE_CHARACTERS =
            Pattern.compile("[\\u00a7\\p{Cc}\\u2028\\u2029\\u202a-\\u202e\\u2066-\\u2069]");

    private PlayerText() {
    }

    public static String plain(@Nullable String value) {
        if (value == null) return "";
        return UNSAFE_CHARACTERS.matcher(value).replaceAll("")
                .replace('&', FULLWIDTH_AMPERSAND)
                .replace('\\', FULLWIDTH_REVERSE_SOLIDUS);
    }

    public static String substitute(String rendered, Map<String, String> playerText) {
        if (playerText.isEmpty()) return rendered;
        return Placeholders.substitute(rendered, plainValues(playerText));
    }

    public static Map<String, String> plainValues(Map<String, String> playerText) {
        Map<String, String> plainValues = new HashMap<>();
        playerText.forEach((name, value) -> plainValues.put(name, plain(value)));
        return plainValues;
    }
}
