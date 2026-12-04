package gg.modl.minecraft.core.locale;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MinimessageRenderer {
    private static final char SECTION = '§';

    private static final String[][] COLORS = {
            {"0", "<black>"}, {"1", "<dark_blue>"}, {"2", "<dark_green>"}, {"3", "<dark_aqua>"},
            {"4", "<dark_red>"}, {"5", "<dark_purple>"}, {"6", "<gold>"}, {"7", "<gray>"},
            {"8", "<dark_gray>"}, {"9", "<blue>"}, {"a", "<green>"}, {"b", "<aqua>"},
            {"c", "<red>"}, {"d", "<light_purple>"}, {"e", "<yellow>"}, {"f", "<white>"},

            {"A", "<green>"}, {"B", "<aqua>"},
            {"C", "<red>"}, {"D", "<light_purple>"}, {"E", "<yellow>"}, {"F", "<white>"}
    };

    private static final String[][] FORMATS_CONCISE = {
            {"n", "<u>"}, {"m", "<st>"}, {"k", "<obf>"}, {"o", "<i>"}, {"l", "<b>"}, {"r", "<r>"},

            {"N", "<u>"}, {"M", "<st>"}, {"K", "<obf>"}, {"O", "<i>"}, {"L", "<b>"}, {"R", "<r>"}
    };

    private static final Pattern AMPERSAND_CODE = Pattern.compile("&([0-9a-fk-or])", Pattern.CASE_INSENSITIVE);

    private MinimessageRenderer() {
    }

    private static String apply(String input, String[][] mappings) {
        String result = input;
        for (String[] mapping : mappings) {
            result = result.replace(SECTION + mapping[0], mapping[1]);
        }
        return result;
    }

    public static String colorize(String text) {
        if (text == null || text.isEmpty()) return text;

        text = toSectionCodes(text);
        text = apply(text, COLORS);
        text = apply(text, FORMATS_CONCISE);

        Pattern pattern = Pattern.compile(Pattern.quote(String.valueOf(SECTION)) + "#([0-9a-fA-F]{6})");
        text = pattern.matcher(text).replaceAll("<#$1>");

        Pattern pattern1 = Pattern.compile(Pattern.quote("&") + "#([0-9a-fA-F]{6})");
        text = pattern1.matcher(text).replaceAll("<#$1>");

        return text;
    }

    @SuppressWarnings("JdkObsolete")
    private static String toSectionCodes(String text) {
        Matcher matcher = AMPERSAND_CODE.matcher(text);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String replacement = String.valueOf(SECTION) + Character.toLowerCase(matcher.group(1).charAt(0));
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
